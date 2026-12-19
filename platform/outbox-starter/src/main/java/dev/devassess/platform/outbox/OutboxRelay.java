package dev.devassess.platform.outbox;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockingTaskExecutor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.scheduling.annotation.Scheduled;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends saved events to Kafka in the order they were saved. A database lock (ShedLock) allows only
 * one relay at a time, even when the service runs several times.
 *
 * <p>If it stops between "sent" and "marked as sent", it sends the event again later. Receivers
 * must therefore accept the same event twice: see {@link ProcessedEvents}.
 *
 * <p>It has its own thread, because waiting for a stopped Kafka must not hold up scheduled jobs.
 */
class OutboxRelay implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final Duration PAUSE = Duration.ofMillis(200);
    private static final Duration PAUSE_AFTER_ERROR = Duration.ofSeconds(2);
    private static final Duration MAX_RUN = Duration.ofSeconds(20);      // must be shorter than the lock
    private static final Duration LOCK = Duration.ofSeconds(60);

    private record Row(UUID id, String topic, String key, String payload, String headers) {
    }

    private final JdbcClient jdbc;
    private final KafkaOperations<String, String> kafka;
    private final LockingTaskExecutor locks;
    private final JsonMapper json;
    private volatile boolean active;
    private volatile Thread thread;
    private boolean failing;

    OutboxRelay(JdbcClient jdbc, KafkaOperations<String, String> kafka, LockingTaskExecutor locks, JsonMapper json) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.locks = locks;
        this.json = json;
    }

    @Override
    public void start() {
        active = true;   // before the thread starts, because it stops when this is false
        thread = Thread.ofVirtual().name("outbox-relay").start(this::run);
    }

    @Override
    public void stop() {
        active = false;
        Thread running = thread;
        if (running != null) {
            running.interrupt();
            try {
                running.join(Duration.ofSeconds(5));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public boolean isRunning() {
        return active;
    }

    private void run() {
        while (active) {
            Duration pause = PAUSE;
            try {
                locks.executeWithLock((LockingTaskExecutor.Task) this::publish,
                        new LockConfiguration(Instant.now(), "outbox-relay", LOCK, Duration.ZERO));
                if (failing) {
                    failing = false;
                    log.info("Events are published again");
                }
            } catch (Throwable e) {
                if (!active) {
                    return;   // the service is stopping
                }
                if (!failing) {
                    failing = true;
                    log.warn("Events cannot be published. Trying again until it works: {}", e.toString());
                }
                pause = PAUSE_AFTER_ERROR;
            }
            try {
                Thread.sleep(pause);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void publish() throws Exception {
        Instant end = Instant.now().plus(MAX_RUN);
        List<Row> rows;
        do {
            rows = jdbc.sql("""
                    SELECT id, topic, msg_key AS key, payload, headers FROM outbox
                    WHERE published_at IS NULL ORDER BY seq LIMIT 100
                    """).query(Row.class).list();
            for (Row row : rows) {
                if (Instant.now().isAfter(end)) {
                    return;
                }
                var message = new ProducerRecord<>(row.topic(), row.key(), row.payload());
                json.readValue(row.headers(), new TypeReference<Map<String, String>>() { })
                        .forEach((name, value) ->
                                message.headers().add(name, value.getBytes(StandardCharsets.UTF_8)));
                kafka.send(message).get(15, TimeUnit.SECONDS);   // wait until Kafka has stored it
                jdbc.sql("UPDATE outbox SET published_at = now() WHERE id = :id").param("id", row.id()).update();
            }
        } while (rows.size() == 100);
    }

    /** Sent events stay for 7 days, which helps when looking for a problem. */
    @Scheduled(cron = "0 37 * * * *")
    void deleteOld() {
        jdbc.sql("DELETE FROM outbox WHERE published_at < now() - interval '7 days'").update();
        jdbc.sql("DELETE FROM processed_events WHERE processed_at < now() - interval '30 days'").update();
    }
}
