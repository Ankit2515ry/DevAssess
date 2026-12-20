package dev.devassess.identity.infra.messaging;

import dev.devassess.identity.infra.persistence.AuditStore;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.kafka.EventReader;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Collects the audit entries of all services. Signing in does not need this, or Kafka. */
@Component
class AuditListener {

    private final EventReader reader;
    private final AuditStore audit;

    AuditListener(EventReader reader, AuditStore audit) {
        this.reader = reader;
        this.audit = audit;
    }

    @KafkaListener(topics = Topics.AUDIT_EVENTS)
    void on(String message) {
        var event = reader.read(message);
        if (event.type().equals("AuditRecorded")) {
            audit.add(event.eventId(), event.occurredAt(), event.producer(),
                    reader.data(event, AuditRecordedV1.class));
        }
    }
}
