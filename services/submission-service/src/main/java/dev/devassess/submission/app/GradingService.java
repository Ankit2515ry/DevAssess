package dev.devassess.submission.app;

import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.Score;
import dev.devassess.grading.model.TestResult;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.GradingCompletedV1;
import dev.devassess.platform.events.GradingFailedV1;
import dev.devassess.platform.events.GradingJobRequestedV1;
import dev.devassess.platform.events.GradingStartedV1;
import dev.devassess.platform.events.SubmissionFailedV1;
import dev.devassess.platform.events.SubmissionGradedV1;
import dev.devassess.platform.events.SubmissionRegradedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.infra.persistence.AttemptStore;
import dev.devassess.submission.infra.persistence.RegradeStore;
import dev.devassess.submission.infra.persistence.SubmissionStore;
import dev.devassess.submission.infra.redis.SubmissionStreams;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The second half of the saga: what the graders report. Every method needs a transaction. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class GradingService {

    private static final Logger log = LoggerFactory.getLogger(GradingService.class);
    private static final int MAX_ATTEMPTS = 3;
    /** Longer than any phase can take. After that, the grader must have died without a trace. */
    private static final Duration PHASE_TIME = Duration.ofMinutes(12);

    private record CategoryScore(BigDecimal score, BigDecimal max) {
    }

    private final SubmissionStore submissions;
    private final AttemptStore attempts;
    private final SubmissionStreams streams;
    private final SubmissionService jobs;
    private final RegradeStore regrades;
    private final Outbox outbox;
    private final JsonMapper json;
    private final MeterRegistry metrics;

    GradingService(SubmissionStore submissions, AttemptStore attempts, SubmissionStreams streams,
            SubmissionService jobs, RegradeStore regrades, Outbox outbox, JsonMapper json, MeterRegistry metrics) {
        this.regrades = regrades;
        this.submissions = submissions;
        this.attempts = attempts;
        this.streams = streams;
        this.jobs = jobs;
        this.outbox = outbox;
        this.json = json;
        this.metrics = metrics;
    }

    public void started(GradingStartedV1 event) {
        if (submissions.running(event.submissionId(), event.attempt(), event.phase(), PHASE_TIME)) {
            attempts.started(event.submissionId(), event.attempt(), event.graderHost());
            streams.changed(event.submissionId());
        }
    }

    public void completed(GradingCompletedV1 result) {
        Submission s = submissions.find(result.submissionId()).orElse(null);
        if (s == null || s.currentAttempt() != result.attempt() || s.status().finished()) {
            log.info("Ignoring a second or late result for {}", result.submissionId());
            return;
        }
        AttemptStore.Rules rules = attempts.rules(s.id(), result.attempt());
        List<ExpectedTest> expected = json.readValue(rules.expectedTests(), new TypeReference<>() { });
        Map<String, BigDecimal> categories = json.readValue(rules.categories(), new TypeReference<>() { });
        Score score = Score.of(categories, expected, result.tests().stream().map(t -> new TestResult(t.id(),
                TestResult.Status.valueOf(t.status()), t.durationMs(), t.message())).toList());
        Map<String, CategoryScore> details = new LinkedHashMap<>();
        score.categories().forEach((name, points) -> details.put(name, new CategoryScore(points, categories.get(name))));

        List<String> integrityFlags = flags(result);
        if (!submissions.graded(s.id(), result.attempt(), score.total(), score.max(), json.writeValueAsString(details),
                result.ignoredFiles(), integrityFlags)) {
            return;   // another instance was faster with the same result
        }
        attempts.finished(result, expected, score);
        for (String flag : integrityFlags) {
            metrics.counter("rj.grading.integrity.failures", "reason", flag).increment();
        }
        metrics.timer("rj.submission.e2e.seconds", "contest", String.valueOf(s.contestId() != null))
                .record(Duration.between(s.submittedAt(), Instant.now()));
        Optional<RegradeStore.Item> regrade = regrades.finish(s.id(), score.total());
        if (regrade.isPresent()) {
            gradedAgain(s, regrade.get(), result, score);
            return;
        }
        outbox.add(Topics.SUBMISSION_EVENTS, s.sessionId(), "submission", s.id(), new SubmissionGradedV1(s.id(),
                s.sessionId(), s.userId(), s.challengeVersionId(), s.kind().name(), result.attempt(), score.total(),
                score.max(), !result.canariesPassed().isEmpty(), Instant.now(),
                s.contestId()));
        streams.changed(s.id());
        log.info("Submission {}: {}, {} of {}", s.id(), result.outcome(), score.total(), score.max());
    }

    /** Another event than the first time: nobody should react as if the candidate had just submitted. */
    private void gradedAgain(Submission s, RegradeStore.Item regrade, GradingCompletedV1 result, Score score) {
        outbox.add(Topics.SUBMISSION_EVENTS, s.sessionId(), "submission", s.id(), new SubmissionRegradedV1(s.id(),
                s.sessionId(), s.userId(), s.challengeVersionId(), s.kind().name(), result.attempt(),
                regrade.scoreBefore(), score.total(), score.max(), !result.canariesPassed().isEmpty(), Instant.now(),
                s.contestId()));
        outbox.add(Topics.AUDIT_EVENTS, regrade.requestedBy(), "submission", s.id(), new AuditRecordedV1(
                regrade.requestedBy(), "SUBMISSION_REGRADED", "submission/" + s.id(), regrade.reason(), Map.of(
                        "revisionBefore", String.valueOf(regrade.fromRevision()),
                        "revision", String.valueOf(regrade.toRevision()),
                        "scoreBefore", String.valueOf(regrade.scoreBefore()), "score", score.total().toString())));
        streams.changed(s.id());
        log.info("Submission {} graded again: {} instead of {}", s.id(), score.total(), regrade.scoreBefore());
    }

    public void failed(GradingFailedV1 event) {
        submissions.find(event.submissionId()).filter(s -> s.currentAttempt() == event.attempt())
                .ifPresent(s -> attemptFailed(s, event.reason()));
    }

    /** Tries again with a longer pause each time, so a short problem of a grader does not matter. */
    public void attemptFailed(Submission s, String reason) {
        int attempt = s.currentAttempt();
        int tries = attempt - s.firstAttempt() + 1;
        if (tries < MAX_ATTEMPTS) {
            if (submissions.nextAttempt(s.id(), attempt, Duration.ofSeconds(15L * tries * tries))) {
                log.warn("Submission {}, attempt {} failed on our side: {}", s.id(), attempt, reason);
                attempts.infrastructureFailed(s.id(), attempt);
                attempts.repeat(s.id(), attempt);
                streams.changed(s.id());
            }
        } else if (s.firstAttempt() > 1) {   // an administrator asked for it, and there may be an old result
            if (submissions.keepOldResult(s.id(), attempt)) {
                log.error("Submission {} could not be graded again: {}", s.id(), reason);
                attempts.infrastructureFailed(s.id(), attempt);
                regrades.finish(s.id(), null);
                streams.changed(s.id());
            }
        } else if (submissions.failed(s.id(), attempt, "GRADING_FAILED")) {
            log.error("Submission {} could not be graded after {} attempts: {}", s.id(), tries, reason);
            attempts.infrastructureFailed(s.id(), attempt);
            outbox.add(Topics.SUBMISSION_EVENTS, s.sessionId(), "submission", s.id(), new SubmissionFailedV1(s.id(),
                    s.sessionId(), s.userId(), s.kind().name(), "GRADING_FAILED"));
            streams.changed(s.id());
        }
    }

    public void sendJobAgain(UUID submissionId, int attempt) {
        jobs.sendJob(json.readValue(attempts.rules(submissionId, attempt).job(), GradingJobRequestedV1.class));
    }

    private static List<String> flags(GradingCompletedV1 result) {
        List<String> flags = new ArrayList<>();
        if (!result.canariesPassed().isEmpty()) {
            flags.add("INTEGRITY_REVIEW");
        }
        if (!result.missing().isEmpty()) {
            flags.add("TESTS_MISSING");
        }
        if (!result.unexpected().isEmpty()) {
            flags.add("TESTS_UNEXPECTED");
        }
        return flags;
    }
}
