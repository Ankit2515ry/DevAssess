package dev.devassess.platform.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.test.KafkaTestContainer;
import dev.devassess.platform.test.PostgresIntegrationTest;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {"spring.application.name=outbox-test", "management.tracing.sampling.probability=1",
        "management.tracing.export.otlp.enabled=false", "management.otlp.metrics.export.enabled=false",
        "management.logging.export.otlp.enabled=false"})
@Import(OutboxIT.Receiver.class)
class OutboxIT extends PostgresIntegrationTest implements KafkaTestContainer {

    private static final String TOPIC = "test.events.v1";

    record ThingHappenedV1(int number) {
    }

    @SpringBootApplication
    static class TestApplication {
    }

    static class Receiver {

        final List<ConsumerRecord<String, String>> messages = new CopyOnWriteArrayList<>();
        final List<String> traceIds = new CopyOnWriteArrayList<>();
        final List<String> deadLetters = new CopyOnWriteArrayList<>();
        final AtomicInteger failures = new AtomicInteger();

        @Autowired
        private Tracer tracer;

        @KafkaListener(topics = TOPIC)
        void on(ConsumerRecord<String, String> message) {
            if (message.value().contains("\"number\": -1")) {
                failures.incrementAndGet();
                throw new IllegalStateException("broken event");
            }
            traceIds.add(tracer.currentSpan().context().traceId());
            messages.add(message);
        }

        @KafkaListener(topics = TOPIC + ".outbox-test.dlt", groupId = "dead-letters")
        void onDeadLetter(String message) {
            deadLetters.add(message);
        }
    }

    @Autowired
    private Outbox outbox;
    @Autowired
    private ProcessedEvents processed;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private Receiver receiver;
    @Autowired
    private EventReader reader;
    @Autowired
    private ObservationRegistry observations;
    @Autowired
    private Tracer tracer;

    @Test
    void publishesInOrderAndContinuesTheTrace() {
        UUID key = UUID.randomUUID();
        String traceId = Observation.createNotStarted("test", observations).observe(() -> {
            transaction.executeWithoutResult(tx -> {
                for (int i = 1; i <= 50; i++) {
                    outbox.add(TOPIC, key, "thing", key, new ThingHappenedV1(i));
                }
            });
            return tracer.currentSpan().context().traceId();
        });

        await().atMost(Duration.ofSeconds(30)).until(() -> numbers(key).size() >= 50);
        assertThat(numbers(key)).isSorted().hasSize(50);
        assertThat(receiver.traceIds).contains(traceId);
        EventEnvelope<?> first = reader.read(receiver.messages.stream()
                .filter(m -> m.key().equals(key.toString())).findFirst().orElseThrow().value());
        assertThat(first.type()).isEqualTo("ThingHappened");
        assertThat(first.version()).isEqualTo(1);
        assertThat(first.producer()).isEqualTo("outbox-test");
    }

    @Test
    void rollbackPublishesNothing() {
        UUID key = UUID.randomUUID();
        transaction.executeWithoutResult(tx -> {
            outbox.add(TOPIC, key, "thing", key, new ThingHappenedV1(1));
            tx.setRollbackOnly();
        });
        UUID marker = UUID.randomUUID();
        transaction.executeWithoutResult(tx -> outbox.add(TOPIC, marker, "thing", marker, new ThingHappenedV1(2)));

        await().atMost(Duration.ofSeconds(30)).until(() -> numbers(marker).size() == 1);
        assertThat(numbers(key)).isEmpty();
    }

    @Test
    void brokenEventGoesToTheDeadLetterTopic() {
        UUID key = UUID.randomUUID();
        transaction.executeWithoutResult(tx -> {
            outbox.add(TOPIC, key, "thing", key, new ThingHappenedV1(-1));
            outbox.add(TOPIC, key, "thing", key, new ThingHappenedV1(7));
        });

        await().atMost(Duration.ofSeconds(70)).until(() -> numbers(key).equals(List.of(7))
                && receiver.deadLetters.stream().anyMatch(m -> m.contains(key.toString())));
        assertThat(receiver.failures).hasValue(4);   // the first try and three more
    }

    @Test
    void needsATransaction() {
        UUID key = UUID.randomUUID();
        assertThatThrownBy(() -> outbox.add(TOPIC, key, "thing", key, new ThingHappenedV1(1)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void sameEventIsHandledOnce() {
        UUID event = UUID.randomUUID();
        transaction.executeWithoutResult(tx -> {
            assertThat(processed.firstTime(event)).isTrue();
            tx.setRollbackOnly();   // the work failed
        });
        assertThat(transaction.<Boolean>execute(tx -> processed.firstTime(event))).isTrue();
        assertThat(transaction.<Boolean>execute(tx -> processed.firstTime(event))).isFalse();
    }

    private List<Integer> numbers(UUID key) {
        return receiver.messages.stream().filter(m -> m.key().equals(key.toString()))
                .map(m -> reader.data(reader.read(m.value()), ThingHappenedV1.class).number()).toList();
    }
}
