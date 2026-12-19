package dev.devassess.workspace.infra.messaging;

import dev.devassess.platform.events.SessionCreatedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.outbox.ProcessedEvents;
import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Only writes down what should happen. The provisioner does the slow work. */
@Component
class SessionEventsListener {

    private final EventReader reader;
    private final ProcessedEvents processed;
    private final SandboxStore sandboxes;

    SessionEventsListener(EventReader reader, ProcessedEvents processed, SandboxStore sandboxes) {
        this.reader = reader;
        this.processed = processed;
        this.sandboxes = sandboxes;
    }

    @KafkaListener(topics = Topics.SESSION_EVENTS)
    @Transactional
    void on(String message) {
        var event = reader.read(message);
        if (!processed.firstTime(event.eventId())) {
            return;
        }
        switch (event.type()) {
            case "SessionCreated" -> {
                SessionCreatedV1 s = reader.data(event, SessionCreatedV1.class);
                sandboxes.insert(new Sandbox(UuidV7.create(), s.sessionId(), s.userId(), s.stackProfile(),
                        s.imageDigest(), s.starterKey(), s.starterSha256(), null, null, SandboxState.CREATING,
                        s.reservationMb(), s.limitMb(), null, null, s.visibleTestCommand()));
            }
            case "SessionCompleted", "SessionFailed", "SessionAbandoned" ->
                    sandboxes.destroySandboxOf(event.aggregateId());
            default -> { }   // not for us
        }
    }
}
