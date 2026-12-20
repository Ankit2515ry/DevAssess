package dev.devassess.submission.infra.messaging;

import dev.devassess.platform.events.SessionExpiredV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.outbox.ProcessedEvents;
import dev.devassess.submission.app.SubmissionService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** When a timer is over, the platform submits for the candidate. */
@Component
class SessionEventsListener {

    private final EventReader reader;
    private final ProcessedEvents processed;
    private final SubmissionService submissions;

    SessionEventsListener(EventReader reader, ProcessedEvents processed, SubmissionService submissions) {
        this.reader = reader;
        this.processed = processed;
        this.submissions = submissions;
    }

    @KafkaListener(topics = Topics.SESSION_EVENTS)
    @Transactional
    void on(String message) {
        var event = reader.read(message);
        if (event.type().equals("SessionExpired") && processed.firstTime(event.eventId())) {
            SessionExpiredV1 expired = reader.data(event, SessionExpiredV1.class);
            submissions.submitExpired(expired.sessionId(), expired.userId(), expired.challengeVersionId(),
                    expired.stackProfile(), expired.contestId());
        }
    }
}
