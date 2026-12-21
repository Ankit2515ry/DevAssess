package dev.devassess.leaderboard.infra.messaging;

import dev.devassess.leaderboard.app.RankingService;
import dev.devassess.leaderboard.infra.persistence.ContestStore;
import dev.devassess.leaderboard.infra.persistence.StandingStore;
import dev.devassess.platform.events.ContestClosedV1;
import dev.devassess.platform.events.ContestScheduledV1;
import dev.devassess.platform.events.SubmissionAcceptedV1;
import dev.devassess.platform.events.SubmissionFailedV1;
import dev.devassess.platform.events.SubmissionGradedV1;
import dev.devassess.platform.events.SubmissionRegradedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserDeletionRequestedV1;
import dev.devassess.platform.events.UserRegisteredV1;
import dev.devassess.platform.events.UserUpdatedV1;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.outbox.ProcessedEvents;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class EventsListener {

    private final EventReader reader;
    private final ProcessedEvents processed;
    private final ContestStore contests;
    private final StandingStore standings;
    private final RankingService ranking;

    EventsListener(EventReader reader, ProcessedEvents processed, ContestStore contests, StandingStore standings,
            RankingService ranking) {
        this.reader = reader;
        this.processed = processed;
        this.contests = contests;
        this.standings = standings;
        this.ranking = ranking;
    }

    @KafkaListener(topics = {Topics.CONTEST_EVENTS, Topics.SUBMISSION_EVENTS, Topics.USER_EVENTS})
    @Transactional
    void on(String message) {
        var event = reader.read(message);
        if (!processed.firstTime(event.eventId())) {
            return;
        }
        switch (event.type()) {
            case "ContestScheduled" -> contests.save(reader.data(event, ContestScheduledV1.class));
            case "ContestClosed" -> {
                ContestClosedV1 closed = reader.data(event, ContestClosedV1.class);
                standings.closed(closed.contestId(), closed.acceptedSubmissions());
            }
            case "SubmissionAccepted" -> {
                SubmissionAcceptedV1 accepted = reader.data(event, SubmissionAcceptedV1.class);
                if (accepted.contestId() != null) {
                    standings.accepted(accepted);
                }
            }
            case "SubmissionGraded" -> {
                SubmissionGradedV1 graded = reader.data(event, SubmissionGradedV1.class);
                if (graded.contestId() != null) {
                    ranking.graded(graded.contestId(), graded.userId(), graded.submissionId(), graded.score(),
                            graded.maxScore());
                }
            }
            case "SubmissionRegraded" -> {
                SubmissionRegradedV1 graded = reader.data(event, SubmissionRegradedV1.class);
                if (graded.contestId() != null) {
                    ranking.graded(graded.contestId(), graded.userId(), graded.submissionId(), graded.score(),
                            graded.maxScore());
                    standings.recalculateSoon(graded.contestId());
                }
            }
            case "SubmissionFailed" -> standings.failed(reader.data(event, SubmissionFailedV1.class).submissionId());
            case "UserRegistered" -> {
                UserRegisteredV1 user = reader.data(event, UserRegisteredV1.class);
                contests.savePlayer(user.userId(), user.displayName());
            }
            case "UserUpdated" -> {
                UserUpdatedV1 user = reader.data(event, UserUpdatedV1.class);
                contests.savePlayer(user.userId(), user.displayName());
            }
            case "UserDeletionRequested" -> {
                UserDeletionRequestedV1 deleted = reader.data(event, UserDeletionRequestedV1.class);
                // Keep the row so contest standings and ranks stay consistent (design 06 §11)
                contests.savePlayer(deleted.userId(), "deleted user");
            }
            default -> { }   // not for us
        }
    }
}
