package dev.devassess.submission.app;

import dev.devassess.platform.events.GradingJobRequestedV1;
import dev.devassess.platform.events.SubmissionAcceptedV1;
import dev.devassess.platform.events.SubmissionRejectedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.domain.SubmissionKind;
import dev.devassess.submission.domain.SubmissionSource;
import dev.devassess.submission.domain.SubmissionStatus;
import dev.devassess.submission.infra.clients.AssessmentClient;
import dev.devassess.submission.infra.clients.AssessmentClient.Permit;
import dev.devassess.submission.infra.clients.ChallengeClient;
import dev.devassess.submission.infra.clients.ChallengeClient.GradingSpec;
import dev.devassess.submission.infra.clients.WorkspaceClient;
import dev.devassess.submission.infra.clients.WorkspaceClient.Snapshot;
import dev.devassess.submission.infra.persistence.AttemptStore;
import dev.devassess.submission.infra.persistence.SubmissionStore;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The first half of the submission saga (design 02 §11): permit, snapshot, job. When this class
 * says "accepted", the files are in S3 and the job is in the outbox, so nothing can be lost.
 */
@Service
public class SubmissionService {

    /** Send the job again after this time. A second result for the same attempt is ignored. */
    static final Duration RESEND_AFTER = Duration.ofMinutes(30);

    private static final Logger log = LoggerFactory.getLogger(SubmissionService.class);
    private static final int MAX_UNFINISHED = 3;
    /** One request needs at most this long. Until then, the reconciler keeps away. */
    private static final Duration REQUEST_TIME = Duration.ofSeconds(90);
    private static final Duration RETRY_PAUSE = Duration.ofSeconds(10);
    /** A candidate who waits gets the workspace back soon. After the deadline nobody waits. */
    private static final Duration GIVE_UP_USER = Duration.ofMinutes(2);
    private static final Duration GIVE_UP_EXPIRED = Duration.ofMinutes(10);

    private final SubmissionStore submissions;
    private final AttemptStore attempts;
    private final AssessmentClient assessment;
    private final WorkspaceClient workspaces;
    private final ChallengeClient challenges;
    private final Outbox outbox;
    private final TransactionOperations transaction;
    private final JsonMapper json;

    SubmissionService(SubmissionStore submissions, AttemptStore attempts, AssessmentClient assessment,
            WorkspaceClient workspaces, ChallengeClient challenges, Outbox outbox, TransactionOperations transaction,
            JsonMapper json) {
        this.submissions = submissions;
        this.attempts = attempts;
        this.assessment = assessment;
        this.workspaces = workspaces;
        this.challenges = challenges;
        this.outbox = outbox;
        this.transaction = transaction;
        this.json = json;
    }

    /** @param key the same key always gives the same submission, however often the request comes */
    public Submission submit(UUID userId, UUID sessionId, SubmissionKind kind, UUID key) {
        Optional<Submission> known = submissions.findByKey(userId, key);
        if (known.isPresent()) {
            return repeated(known.get(), sessionId, kind);
        }
        if (submissions.countUnfinished(sessionId) >= MAX_UNFINISHED) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_SUBMISSIONS", "Too many submissions",
                    "Please wait until one of your submissions is graded.");
        }
        Permit permit = call("assessment-service", () ->
                assessment.permit(sessionId, new AssessmentClient.PermitRequest(key, userId, kind.name())));
        Submission submission = create(sessionId, userId, permit.challengeVersionId(), permit.stackProfile(), kind,
                SubmissionSource.USER, key, permit.contestId());
        if (!submissions.insert(submission, REQUEST_TIME)) {
            // The same request at the same moment, or the session has a final submission already
            return submissions.findByKey(userId, key).map(s -> repeated(s, sessionId, kind))
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "ALREADY_SUBMITTED",
                            "Already submitted", "This session already has its final submission."));
        }
        return continueSnapshot(submission);
    }

    /** Called when a timer is over. Only writes down what to do; the reconciler does it at once. */
    public void submitExpired(UUID sessionId, UUID userId, UUID challengeVersionId, String stackProfile,
            UUID contestId) {
        submissions.insert(create(sessionId, userId, challengeVersionId, stackProfile, SubmissionKind.FINAL,
                SubmissionSource.AUTO_EXPIRY, null, contestId), Duration.ZERO);
    }

    public Submission get(UUID id, UUID userId) {
        return submissions.find(id).filter(s -> s.userId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SUBMISSION_NOT_FOUND",
                        "Submission not found", "You have no submission with this id."));
    }

    public List<Submission> list(UUID sessionId, UUID userId) {
        return submissions.listOfSession(sessionId, userId);
    }

    private Submission repeated(Submission submission, UUID sessionId, SubmissionKind kind) {
        if (!submission.sessionId().equals(sessionId) || submission.kind() != kind) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_KEY_REUSED", "Key used before",
                    "This Idempotency-Key belongs to another request.");
        }
        if (submission.status() == SubmissionStatus.REJECTED) {
            throw rejected(submission.failureReason());
        }
        // 202 promises that the files are stored. If they are not yet, help instead of promising it.
        return submission.status() == SubmissionStatus.SNAPSHOTTING ? continueSnapshot(submission) : submission;
    }

    /**
     * Stores the files and queues the job. Every part can be repeated, so the reconciler calls it
     * again after a crash or an error.
     */
    Submission continueSnapshot(Submission s) {
        boolean byUser = s.source() == SubmissionSource.USER;
        GradingSpec spec;
        Snapshot archive;
        try {
            spec = spec(s.challengeVersionId(), s.stackProfile());
            archive = call("workspace-service", () -> workspaces.snapshot(s.sessionId(),
                    new WorkspaceClient.SnapshotRequest(s.id(), s.kind() == SubmissionKind.FINAL, byUser)));
        } catch (ApiException e) {
            boolean hopeless = e.code().equals("SUBMISSION_TOO_LARGE") || e.code().equals("GRADING_NOT_AVAILABLE");
            boolean tooLate = s.submittedAt().plus(byUser ? GIVE_UP_USER : GIVE_UP_EXPIRED).isBefore(Instant.now());
            if (hopeless || tooLate) {
                String reason = hopeless ? e.getMessage() : "Your files could not be stored. Please try again.";
                reject(s, reason);
                throw rejected(reason);
            }
            log.warn("Submission {} is not stored yet, trying again soon: {}", s.id(), e.toString());
            submissions.lookAgainIn(s.id(), RETRY_PAUSE);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SUBMISSION_DELAYED", "Submission delayed",
                    "Your files are not stored yet. We keep trying.");
        }
        transaction.executeWithoutResult(tx -> {
            if (!submissions.queued(s.id(), archive, spec.graderRevision(), RESEND_AFTER)) {
                return;   // somebody else was faster
            }
            GradingJobRequestedV1 job = job(s, 1, spec, new GradingJobRequestedV1.File(archive.key(), archive.sha256()));
            startAttempt(job, spec);
            outbox.add(Topics.SUBMISSION_EVENTS, s.sessionId(), "submission", s.id(), new SubmissionAcceptedV1(s.id(),
                    s.sessionId(), s.userId(), s.challengeVersionId(), s.kind().name(), s.source().name(),
                    s.submittedAt(), s.contestId()));
        });
        return submissions.find(s.id()).orElseThrow();
    }

    /** Call this inside a transaction. */
    void startAttempt(GradingJobRequestedV1 job, GradingSpec spec) {
        attempts.insert(job.submissionId(), job.attempt(), spec.graderRevision(), new AttemptStore.Rules(
                json.writeValueAsString(job), json.writeValueAsString(spec.expectedTests()),
                json.writeValueAsString(spec.categories())));
        sendJob(job);
    }

    /** The newest hidden tests and rules of the challenge version. */
    GradingSpec spec(UUID challengeVersionId, String stackProfile) {
        return call("challenge-service", () -> challenges.grading(challengeVersionId, stackProfile));
    }

    /** Call this inside a transaction. */
    void sendJob(GradingJobRequestedV1 job) {
        outbox.add(Topics.GRADING_JOBS, job.submissionId(), "submission", job.submissionId(), job);
    }

    private void reject(Submission s, String reason) {
        boolean changed = Boolean.TRUE.equals(transaction.execute(tx -> {
            boolean rejected = submissions.rejected(s.id(), reason);
            if (rejected) {
                outbox.add(Topics.SUBMISSION_EVENTS, s.sessionId(), "submission", s.id(), new SubmissionRejectedV1(
                        s.id(), s.sessionId(), s.userId(), s.kind().name(), reason));
            }
            return rejected;
        }));
        if (changed && s.kind() == SubmissionKind.FINAL && s.source() == SubmissionSource.USER) {
            // The compensation of the saga: the candidate can go on working
            try {
                assessment.release(s.sessionId(), s.idempotencyKey());
            } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
                log.warn("Permit of session {} is not released. assessment-service will do it later: {}",
                        s.sessionId(), e.toString());
            }
        }
    }

    private static Submission create(UUID sessionId, UUID userId, UUID versionId, String stack, SubmissionKind kind,
            SubmissionSource source, UUID key, UUID contestId) {
        return new Submission(UuidV7.create(), sessionId, userId, versionId, stack, kind, source,
                SubmissionStatus.SNAPSHOTTING, null, null, key, 1, null, null, null, List.of(), List.of(),
                Instant.now(), null, contestId, null, 1, null);
    }

    static GradingJobRequestedV1 job(Submission s, int attempt, GradingSpec spec, GradingJobRequestedV1.File archive) {
        var g = spec.grading();
        return new GradingJobRequestedV1(s.id(), attempt, spec.slug(), s.stackProfile(), spec.imageDigest(),
                new GradingJobRequestedV1.File(spec.starterKey(), spec.starterSha256()),
                archive,
                new GradingJobRequestedV1.File(spec.hiddenTestsKey(), spec.hiddenTestsSha256()),
                spec.graderRevision(), spec.editable(), spec.deny(),
                new GradingJobRequestedV1.Commands(g.mode().name(), g.buildCommand(), g.testCommand(),
                        g.startCommand(), g.reports(), g.timeoutSeconds()),
                spec.runnerImageDigest(),
                spec.app() == null ? null : new GradingJobRequestedV1.App(spec.app().port(), spec.app().healthPath(),
                        spec.app().startTimeoutSeconds()),
                spec.expectedTests().stream().map(t -> t.id()).toList(), spec.canaries());
    }

    /** Errors of the other service keep their code and text; everything else becomes 503. */
    private static <T> T call(String service, Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpClientErrorException e) {
            ProblemDetail problem = e.getStatusCode().value() == 401 || e.getStatusCode().value() == 403 ? null
                    : e.getResponseBodyAs(ProblemDetail.class);
            if (problem == null || problem.getProperties() == null || problem.getProperties().get("code") == null) {
                throw unavailable(service, e);
            }
            ApiException known = new ApiException(HttpStatus.valueOf(e.getStatusCode().value()),
                    problem.getProperties().get("code").toString(), problem.getTitle(), problem.getDetail());
            known.initCause(e);
            throw known;
        } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
            throw unavailable(service, e);
        }
    }

    private static ApiException unavailable(String service, Exception cause) {
        log.warn("{} did not answer: {}", service, cause.toString());
        ApiException error = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "Service Unavailable", "The service is not available right now. Please try again soon.");
        error.initCause(cause);
        return error;
    }

    private static ApiException rejected(String reason) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "SUBMISSION_REJECTED", "Submission rejected", reason);
    }
}
