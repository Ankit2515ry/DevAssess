package dev.devassess.submission.app;

import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.GradingJobRequestedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.infra.clients.ChallengeClient.GradingSpec;
import dev.devassess.submission.infra.persistence.AttemptStore;
import dev.devassess.submission.infra.persistence.RegradeStore;
import dev.devassess.submission.infra.persistence.RegradeStore.Item;
import dev.devassess.submission.infra.persistence.RegradeStore.Version;
import dev.devassess.submission.infra.persistence.SubmissionStore;
import dev.devassess.submission.infra.redis.SubmissionStreams;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.json.JsonMapper;

/**
 * Grades submissions again after a hidden test was corrected (design 04 §14). A request only writes
 * down what to do. A timer then starts the submissions, a few at a time, and from there on they take
 * the same way as new ones.
 */
@Service
public class RegradeService {

    /** More would push the jobs of people who wait for their result to the back of the queue. */
    private static final int MAX_RUNNING = 2;
    private static final Logger log = LoggerFactory.getLogger(RegradeService.class);

    /** @param latestRevision null if challenge-service did not answer */
    public record VersionState(Version version, Integer latestRevision, boolean outdated) {
    }

    private final RegradeStore regrades;
    private final SubmissionStore submissions;
    private final AttemptStore attempts;
    private final SubmissionService service;
    private final SubmissionStreams streams;
    private final Outbox outbox;
    private final TransactionOperations transaction;
    private final JsonMapper json;

    RegradeService(RegradeStore regrades, SubmissionStore submissions, AttemptStore attempts,
            SubmissionService service, SubmissionStreams streams, Outbox outbox, TransactionOperations transaction,
            JsonMapper json) {
        this.regrades = regrades;
        this.submissions = submissions;
        this.attempts = attempts;
        this.service = service;
        this.streams = streams;
        this.outbox = outbox;
        this.transaction = transaction;
        this.json = json;
    }

    /** @param id chosen by the caller; the same id twice does nothing the second time */
    public void one(UUID id, UUID submissionId, String reason, UUID admin) {
        Submission s = submissions.find(submissionId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "SUBMISSION_NOT_FOUND", "Submission not found", "There is no submission with this id."));
        transaction.executeWithoutResult(tx -> {
            if (!regrades.insert(id, null, reason, admin)) {
                return;
            }
            if (!regrades.addOne(id, submissionId)) {
                throw new ApiException(HttpStatus.CONFLICT, "CANNOT_REGRADE", "Cannot grade again",
                        "The submission is " + s.status() + ", or it is being graded again already.");
            }
            audit(admin, "SUBMISSION_REGRADE_REQUESTED", "submission/" + submissionId, reason, Map.of());
        });
    }

    /** All submissions of this version whose result comes from older hidden tests. */
    public void allOutdated(UUID id, UUID challengeVersionId, String reason, UUID admin) {
        Version version = regrades.versions().stream()
                .filter(v -> v.challengeVersionId().equals(challengeVersionId)).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "VERSION_NOT_FOUND", "Version not found",
                        "Nothing was submitted for this version."));
        int latest = service.spec(challengeVersionId, version.stackProfile()).graderRevision();
        transaction.executeWithoutResult(tx -> {
            if (!regrades.insert(id, challengeVersionId, reason, admin)) {
                return;
            }
            int count = regrades.addOutdated(id, challengeVersionId, latest);
            if (count == 0) {
                throw new ApiException(HttpStatus.CONFLICT, "NOTHING_TO_REGRADE", "Nothing to grade again",
                        "All results come from the newest hidden tests already (revision " + latest + ").");
            }
            audit(admin, "BULK_REGRADE_REQUESTED", "challenge-version/" + challengeVersionId, reason,
                    Map.of("submissions", String.valueOf(count), "revision", String.valueOf(latest)));
        });
    }

    public List<VersionState> versions() {
        return regrades.versions().stream().map(v -> {
            Integer latest = null;
            try {
                latest = service.spec(v.challengeVersionId(), v.stackProfile()).graderRevision();
            } catch (ApiException e) {
                log.info("The newest hidden tests of {} are unknown: {}", v.slug(), e.getMessage());
            }
            return new VersionState(v, latest, latest != null
                    && (v.oldestRevision() == null || v.oldestRevision() < latest));
        }).sorted(Comparator.comparing(VersionState::outdated).reversed()).toList();
    }

    @Scheduled(fixedDelay = 2_000)
    void startWaiting() {
        while (Boolean.TRUE.equals(transaction.execute(tx -> regrades.nextWaiting(MAX_RUNNING)
                .map(this::start).orElse(false)))) {
            log.debug("One more submission is graded again");
        }
    }

    /** @return false to stop for now */
    private boolean start(Item item) {
        Submission s = submissions.find(item.submissionId()).orElseThrow();
        GradingSpec spec;
        try {
            // Inside the transaction, so that no other instance takes the same one. It needs milliseconds.
            spec = service.spec(s.challengeVersionId(), s.stackProfile());
        } catch (ApiException e) {
            if (e.code().equals("SERVICE_UNAVAILABLE")) {
                return false;   // later
            }
            log.error("Submission {} cannot be graded again: {}", s.id(), e.getMessage());
            regrades.finish(s.id(), null);
            return true;
        }
        var first = json.readValue(attempts.rules(s.id(), 1).job(), GradingJobRequestedV1.class);
        var attempt = submissions.gradeAgain(s.id(), SubmissionService.RESEND_AFTER);
        if (attempt.isEmpty()) {
            regrades.finish(s.id(), null);
            return true;
        }
        service.startAttempt(SubmissionService.job(s, attempt.get(), spec, first.archive()), spec);
        regrades.running(s.id(), spec.graderRevision());
        streams.changed(s.id());
        return true;
    }

    private void audit(UUID admin, String action, String target, String reason, Map<String, String> details) {
        outbox.add(Topics.AUDIT_EVENTS, admin, "user", admin,
                new AuditRecordedV1(admin, action, target, reason, details));
    }
}
