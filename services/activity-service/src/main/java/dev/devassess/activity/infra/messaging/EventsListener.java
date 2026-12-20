package dev.devassess.activity.infra.messaging;

import dev.devassess.activity.domain.RecordedSession;
import dev.devassess.activity.infra.mongo.ActivityStore;
import dev.devassess.activity.infra.mongo.SessionStore;
import dev.devassess.platform.events.ActivityRecordedV1;
import dev.devassess.platform.events.SessionActivatedV1;
import dev.devassess.platform.events.SessionCreatedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserRegisteredV1;
import dev.devassess.platform.events.UserUpdatedV1;
import dev.devassess.platform.kafka.EventReader;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * There is no table of processed events as in the other services: MongoDB is another database, and
 * every step here can simply be repeated.
 */
@Component
class EventsListener {

    private final EventReader reader;
    private final ActivityStore activity;
    private final SessionStore sessions;

    EventsListener(EventReader reader, ActivityStore activity, SessionStore sessions) {
        this.reader = reader;
        this.activity = activity;
        this.sessions = sessions;
    }

    @KafkaListener(id = "activity-writer", groupId = "${spring.application.name}-writer", topics = Topics.ACTIVITY_EVENTS)
    void activity(String message) {
        var event = reader.read(message);
        if (event.type().equals("ActivityRecorded")) {
            ActivityRecordedV1 batch = reader.data(event, ActivityRecordedV1.class);
            String mode = sessions.find(batch.sessionId()).map(RecordedSession::mode).orElse("CONTEST");
            activity.add(batch.sessionId(), event.eventId(), batch.events(),
                    event.occurredAt().plus(RecordedSession.retention(mode)));
        }
    }

    @KafkaListener(id = "activity-sessions", groupId = "${spring.application.name}", topics = {Topics.SESSION_EVENTS,
            Topics.USER_EVENTS})
    void sessionsAndPeople(String message) {
        var event = reader.read(message);
        switch (event.type()) {
            case "SessionCreated" -> {
                SessionCreatedV1 created = reader.data(event, SessionCreatedV1.class);
                if (Boolean.TRUE.equals(created.recorded())) {
                    sessions.created(created, event.occurredAt());
                }
            }
            case "SessionActivated" -> sessions.started(event.aggregateId(),
                    reader.data(event, SessionActivatedV1.class).startedAt());
            case "SessionExpired", "SessionCompleted", "SessionFailed", "SessionAbandoned" ->
                    sessions.ended(event.aggregateId(), event.occurredAt());
            case "UserRegistered" -> {
                UserRegisteredV1 user = reader.data(event, UserRegisteredV1.class);
                sessions.saveName(user.userId(), user.displayName());
            }
            case "UserUpdated" -> {
                UserUpdatedV1 user = reader.data(event, UserUpdatedV1.class);
                sessions.saveName(user.userId(), user.displayName());
            }
            default -> { }   // not for us
        }
    }
}
