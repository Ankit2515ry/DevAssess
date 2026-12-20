package dev.devassess.stream;

import dev.devassess.platform.events.ActivityRecordedV1;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends commands and test results of recorded sessions to activity-service (design 06 §11). The
 * terminal is more important than the recording: if Kafka is down, entries are lost and the
 * terminal goes on. That is why they do not go through an outbox.
 */
@Component
class ActivityRecorder implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ActivityRecorder.class);

    private final KafkaOperations<String, String> kafka;
    private final JsonMapper json;
    /** Kafka can block the caller for seconds, and the threads of the connections must never wait. */
    private final ExecutorService sender = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(1000), Thread.ofPlatform().name("activity-").factory(),
            (task, executor) -> log.warn("Too many entries are waiting for Kafka. One is lost."));

    ActivityRecorder(KafkaOperations<String, String> kafka, JsonMapper json) {
        this.kafka = kafka;
        this.json = json;
    }

    void command(UUID session, int terminal, String line) {
        send(session, UuidV7.create(), "TERMINAL", line, Map.of("terminal", String.valueOf(terminal)));
    }

    /** The agent sends the last result again after every connection. The same id makes it one entry. */
    void tests(UUID session, JsonNode result) {
        String run = result.path("runId").asString("");
        send(session, UUID.nameUUIDFromBytes(("tests " + run).getBytes(StandardCharsets.UTF_8)), "TESTS", null,
                Map.of("outcome", result.path("outcome").asString(""),
                        "passed", String.valueOf(result.path("passed").asInt(0)),
                        "failed", String.valueOf(result.path("failed").asInt(0))));
    }

    private void send(UUID session, UUID id, String type, String text, Map<String, String> data) {
        var entry = new ActivityRecordedV1.Event(Instant.now(), type, null, text, null, false, data);
        var event = new EventEnvelope<>(id, "ActivityRecorded", 1, Instant.now(), "stream-gateway", "session", session,
                new ActivityRecordedV1(session, "STREAM", List.of(entry)));
        sender.execute(() -> {
            try {
                kafka.send(Topics.ACTIVITY_EVENTS, session.toString(), json.writeValueAsString(event))
                        .whenComplete((sent, error) -> failed(session, error));
            } catch (RuntimeException e) {
                failed(session, e);
            }
        });
    }

    private static void failed(UUID session, Throwable error) {
        if (error != null) {
            log.warn("An entry for the recording of session {} is lost: {}", session, error.toString());
        }
    }

    @Override
    public void destroy() {
        sender.shutdown();
    }
}
