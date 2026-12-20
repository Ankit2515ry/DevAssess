package dev.devassess.assessment.infra.messaging;

import dev.devassess.assessment.app.SessionService;
import dev.devassess.platform.events.SandboxFailedV1;
import dev.devassess.platform.events.SandboxLostV1;
import dev.devassess.platform.events.SandboxReadyV1;
import dev.devassess.platform.events.SandboxRestoredV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.outbox.ProcessedEvents;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class SandboxEventsListener {

    private final EventReader reader;
    private final ProcessedEvents processed;
    private final SessionService sessions;

    SandboxEventsListener(EventReader reader, ProcessedEvents processed, SessionService sessions) {
        this.reader = reader;
        this.processed = processed;
        this.sessions = sessions;
    }

    @KafkaListener(topics = Topics.SANDBOX_EVENTS)
    @Transactional
    void on(String message) {
        var event = reader.read(message);
        if (!processed.firstTime(event.eventId())) {
            return;
        }
        switch (event.type()) {
            case "SandboxReady" -> sessions.sandboxReady(reader.data(event, SandboxReadyV1.class).sessionId());
            case "SandboxLost" -> {
                SandboxLostV1 lost = reader.data(event, SandboxLostV1.class);
                sessions.sandboxLost(lost.sessionId(), lost.lostAt());
            }
            case "SandboxRestored" -> {
                SandboxRestoredV1 restored = reader.data(event, SandboxRestoredV1.class);
                sessions.sandboxRestored(restored.sessionId(), restored.downtimeSeconds());
            }
            case "SandboxFailed" -> {
                SandboxFailedV1 failed = reader.data(event, SandboxFailedV1.class);
                sessions.fail(failed.sessionId(), failed.reason());
            }
            default -> { }   // not for us
        }
    }
}
