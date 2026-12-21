package dev.devassess.notification.infra.messaging;

import dev.devassess.notification.app.NotificationService;
import dev.devassess.notification.domain.Notification;
import dev.devassess.notification.infra.persistence.AudienceStore;
import dev.devassess.platform.events.ContestCancelledV1;
import dev.devassess.platform.events.ContestScheduledV1;
import dev.devassess.platform.events.RegistrationCreatedV1;
import dev.devassess.platform.events.SendNotificationV1;
import dev.devassess.platform.events.SubmissionGradedV1;
import dev.devassess.platform.events.SubmissionRegradedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserDeletionRequestedV1;
import dev.devassess.platform.events.UserRegisteredV1;
import dev.devassess.platform.events.UserUpdatedV1;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.outbox.ProcessedEvents;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class EventsListener {

    private final EventReader reader;
    private final ProcessedEvents processed;
    private final NotificationService notifications;
    private final AudienceStore audience;

    EventsListener(EventReader reader, ProcessedEvents processed, NotificationService notifications,
            AudienceStore audience) {
        this.reader = reader;
        this.processed = processed;
        this.notifications = notifications;
        this.audience = audience;
    }

    @KafkaListener(topics = {Topics.USER_EVENTS, Topics.CONTEST_EVENTS, Topics.SUBMISSION_EVENTS,
            Topics.NOTIFICATION_COMMANDS})
    @Transactional
    void on(String message) {
        var event = reader.read(message);
        if (!processed.firstTime(event.eventId())) {
            return;
        }
        switch (event.type()) {
            case "UserRegistered" -> {
                UserRegisteredV1 user = reader.data(event, UserRegisteredV1.class);
                audience.saveContact(user.userId(), user.displayName(), user.email(), event.occurredAt());
            }
            case "UserUpdated" -> {
                UserUpdatedV1 user = reader.data(event, UserUpdatedV1.class);
                audience.saveContact(user.userId(), user.displayName(), user.email(), event.occurredAt());
            }
            case "UserDeletionRequested" ->
                    audience.deleteUser(reader.data(event, UserDeletionRequestedV1.class).userId());
            case "ContestScheduled" -> audience.saveContest(reader.data(event, ContestScheduledV1.class));
            case "RegistrationCreated" -> {
                RegistrationCreatedV1 registration = reader.data(event, RegistrationCreatedV1.class);
                audience.saveRegistration(registration.contestId(), registration.userId());
            }
            case "ContestCancelled" -> notifications.contestCancelled(
                    reader.data(event, ContestCancelledV1.class).contestId(), event.occurredAt());
            case "SubmissionGraded" -> {
                SubmissionGradedV1 graded = reader.data(event, SubmissionGradedV1.class);
                // MANUAL ones are made while the candidate looks at the page, so it needs no message
                if (graded.kind().equals("FINAL")) {
                    notifications.notify(graded.userId(), Notification.RESULT_READY, Map.of(
                            "sessionId", graded.sessionId().toString(),
                            "submissionId", graded.submissionId().toString(),
                            "score", graded.score().stripTrailingZeros().toPlainString(),
                            "maxScore", graded.maxScore().stripTrailingZeros().toPlainString()), event.occurredAt());
                }
            }
            case "SubmissionRegraded" -> {
                SubmissionRegradedV1 graded = reader.data(event, SubmissionRegradedV1.class);
                BigDecimal before = graded.scoreBefore();
                if (before == null || before.compareTo(graded.score()) != 0) {   // the same score is no news
                    notifications.notify(graded.userId(), Notification.RESULT_CHANGED, Map.of(
                            "sessionId", graded.sessionId().toString(),
                            "submissionId", graded.submissionId().toString(),
                            "scoreBefore", before == null ? "" : before.stripTrailingZeros().toPlainString(),
                            "score", graded.score().stripTrailingZeros().toPlainString(),
                            "maxScore", graded.maxScore().stripTrailingZeros().toPlainString()), event.occurredAt());
                }
            }
            case "SendNotification" -> {
                SendNotificationV1 command = reader.data(event, SendNotificationV1.class);
                notifications.notify(command.userId(), command.type(), command.data(), event.occurredAt());
            }
            default -> { }   // not for us
        }
    }
}
