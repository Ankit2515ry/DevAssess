package dev.devassess.activity.infra.messaging;

import dev.devassess.platform.events.ActivityRecordedV1;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.web.ApiException;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends to Kafka and waits for the answer. There is no outbox, because nothing is written to a
 * database in the same request: if Kafka fails, the caller gets an error and nothing has happened.
 */
@Component
public class EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);

    private final KafkaOperations<String, String> kafka;
    private final JsonMapper json;

    EventPublisher(KafkaOperations<String, String> kafka, JsonMapper json) {
        this.kafka = kafka;
        this.json = json;
    }

    public void activity(UUID batchId, ActivityRecordedV1 batch) {
        send(Topics.ACTIVITY_EVENTS, batch.sessionId(), new EventEnvelope<>(batchId, "ActivityRecorded", 1,
                Instant.now(), "activity-service", "session", batch.sessionId(), batch));
    }

    public void audit(AuditRecordedV1 entry) {
        send(Topics.AUDIT_EVENTS, entry.actorId(), new EventEnvelope<>(UuidV7.create(), "AuditRecorded", 1,
                Instant.now(), "activity-service", "user", entry.actorId(), entry));
    }

    private void send(String topic, UUID key, EventEnvelope<?> event) {
        try {
            kafka.send(topic, key.toString(), json.writeValueAsString(event)).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(e);
        } catch (ExecutionException | TimeoutException | KafkaException e) {
            throw unavailable(e);
        }
    }

    private static ApiException unavailable(Exception cause) {
        log.warn("Kafka did not take an event: {}", cause.toString());
        ApiException error = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "Service Unavailable", "This is not available right now. Please try again soon.");
        error.initCause(cause);
        return error;
    }
}
