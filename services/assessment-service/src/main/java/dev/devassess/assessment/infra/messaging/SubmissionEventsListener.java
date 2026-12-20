package dev.devassess.assessment.infra.messaging;

import dev.devassess.assessment.app.ContestService;
import dev.devassess.assessment.app.SessionService;
import dev.devassess.platform.events.SubmissionAcceptedV1;
import dev.devassess.platform.events.SubmissionRejectedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.outbox.ProcessedEvents;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The final submission ends a session. Every submission of a contest is counted. */
@Component
class SubmissionEventsListener {

    private final EventReader reader;
    private final ProcessedEvents processed;
    private final SessionService sessions;
    private final ContestService contests;

    SubmissionEventsListener(EventReader reader, ProcessedEvents processed, SessionService sessions,
            ContestService contests) {
        this.reader = reader;
        this.processed = processed;
        this.sessions = sessions;
        this.contests = contests;
    }

    @KafkaListener(topics = Topics.SUBMISSION_EVENTS)
    @Transactional
    void on(String message) {
        var event = reader.read(message);
        if (!processed.firstTime(event.eventId())) {
            return;
        }
        switch (event.type()) {
            case "SubmissionAccepted" -> {
                SubmissionAcceptedV1 accepted = reader.data(event, SubmissionAcceptedV1.class);
                if (accepted.contestId() != null) {
                    contests.submissionAccepted(accepted.contestId());
                }
                if (accepted.kind().equals("FINAL")) {
                    sessions.finalSubmissionStored(accepted.sessionId());
                }
            }
            case "SubmissionRejected" -> {
                SubmissionRejectedV1 rejected = reader.data(event, SubmissionRejectedV1.class);
                if (rejected.kind().equals("FINAL")) {
                    sessions.finalSubmissionRejected(rejected.sessionId(), rejected.reason());
                }
            }
            default -> { }   // not for us
        }
    }
}
