package dev.devassess.assessment.app;

import dev.devassess.assessment.app.ContestService.ContestEntry;
import dev.devassess.assessment.domain.Session;
import dev.devassess.assessment.domain.SessionMode;
import dev.devassess.assessment.domain.SessionStatus;
import dev.devassess.assessment.infra.clients.ChallengeClient.LaunchSpec;
import dev.devassess.assessment.infra.persistence.SessionStore;
import dev.devassess.platform.events.SessionActivatedV1;
import dev.devassess.platform.events.SessionCompletedV1;
import dev.devassess.platform.events.SessionCreatedV1;
import dev.devassess.platform.events.SessionExpiredV1;
import dev.devassess.platform.events.SessionFailedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Every change of a session and its event are stored in one transaction. */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);

    private final SessionStore sessions;
    private final ChallengeGateway challenges;
    private final ContestService contests;
    private final Outbox outbox;
    private final TransactionOperations transaction;
    private final Duration timedLimit;

    SessionService(SessionStore sessions, ChallengeGateway challenges, ContestService contests, Outbox outbox,
            TransactionOperations transaction, @Value("${devassess.timed-limit:#{null}}") Duration timedLimit) {
        this.timedLimit = timedLimit;   // only for trying out the timer on a developer's computer
        if (timedLimit != null) {
            log.warn("Every timed session lasts {}, whatever the challenge says", timedLimit);
        }
        this.sessions = sessions;
        this.challenges = challenges;
        this.contests = contests;
        this.outbox = outbox;
        this.transaction = transaction;
    }

    /**
     * @param contestId only for the mode CONTEST
     * @param rulesAccepted needed for every mode with recording, so for all except PRACTICE
     * @param idempotencyKey the same key always gives the same session; may be null
     */
    public Session start(UUID userId, String challengeSlug, String stackProfile, SessionMode mode,
            UUID contestId, boolean rulesAccepted, UUID idempotencyKey) {
        Optional<Session> existing = idempotencyKey == null ? Optional.empty()
                : sessions.findByKey(userId, idempotencyKey);
        if (existing.isPresent()) {
            return sameRequest(existing.get(), challengeSlug, stackProfile, mode, contestId);
        }
        if (mode == SessionMode.ASSESSMENT || (mode == SessionMode.CONTEST) != (contestId != null)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MODE_NOT_AVAILABLE", "Mode not available",
                    "Use PRACTICE, TIMED, or CONTEST together with the id of a contest.");
        }
        boolean recorded = mode != SessionMode.PRACTICE;
        if (recorded && !rulesAccepted) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "RULES_NOT_ACCEPTED", "Rules not accepted",
                    "This session is recorded for a review. Please accept the rules first.");
        }
        ContestEntry entry = contestId == null ? null : contests.entry(contestId, userId, challengeSlug);
        LaunchSpec spec = entry == null ? challenges.launchSpec(challengeSlug, stackProfile)
                : challenges.launchSpec(entry.challengeVersionId(), stackProfile);   // not in the transaction: slow
        UUID id = UuidV7.create();
        Session session = new Session(id, userId, mode, challengeSlug, spec.challengeVersionId(),
                spec.stackProfile(), SessionStatus.PROVISIONING, null, spec.aiPolicy(), Instant.now(),
                mode == SessionMode.PRACTICE ? null : timeLimit(spec), null, null, null, 0, null, contestId,
                entry == null ? null : entry.slug(), recorded);
        try {
            transaction.executeWithoutResult(tx -> {
                sessions.insert(session, idempotencyKey);
                publish(id, new SessionCreatedV1(id, userId, mode.name(), spec.challengeVersionId(),
                        spec.stackProfile(), spec.imageDigest(), spec.reservationMb(), spec.limitMb(),
                        spec.starterKey(), spec.starterSha256(), spec.visibleTestCommand(), challengeSlug,
                        session.contestSlug(), recorded));
            });
        } catch (DuplicateKeyException e) {
            // Perhaps the same request, at the same moment
            existing = idempotencyKey == null ? Optional.empty() : sessions.findByKey(userId, idempotencyKey);
            if (existing.isPresent()) {
                return sameRequest(existing.get(), challengeSlug, stackProfile, mode, contestId);
            }
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_ALREADY_OPEN", "Session already open",
                    "You have an open session for this challenge. Continue or end it first.");
        }
        return session;
    }

    private static Session sameRequest(Session session, String challengeSlug, String stackProfile, SessionMode mode,
            UUID contestId) {
        if (session.challengeSlug().equals(challengeSlug) && session.stackProfile().equals(stackProfile)
                && session.mode() == mode && Objects.equals(session.contestId(), contestId)) {
            return session;
        }
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_KEY_REUSED", "Key used before",
                "This Idempotency-Key belongs to another request.");
    }

    private int timeLimit(LaunchSpec spec) {
        return timedLimit != null ? (int) timedLimit.toSeconds() : spec.timeLimitMinutes() * 60;
    }

    /**
     * Asks whether a submission is allowed now. MANUAL changes nothing: it is for practice, and for
     * contests, where every submission counts. FINAL stops the session: from now on only this permit
     * can submit.
     */
    public Session permitSubmission(UUID id, UUID userId, UUID permit, boolean isFinal) {
        Session session = get(id, userId);
        if (isFinal ? session.mode() == SessionMode.PRACTICE : session.mode() == SessionMode.TIMED) {
            throw new ApiException(HttpStatus.CONFLICT, "WRONG_SUBMISSION_KIND", "Wrong kind of submission",
                    isFinal ? "Practice sessions have only MANUAL submissions."
                            : "This session has only one submission, the FINAL one.");
        }
        boolean allowed = isFinal ? sessions.permitFinal(id, userId, permit)
                : session.status() == SessionStatus.ACTIVE
                        && (session.deadlineAt() == null || Instant.now().isBefore(session.deadlineAt()));
        if (!allowed) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_NOT_ACTIVE", "Session is not active",
                    "The session is " + get(id, userId).status() + ", so nothing can be submitted.");
        }
        return session;
    }

    public void releasePermit(UUID id, UUID permit) {
        sessions.releasePermit(id, permit);
    }

    /** Call this inside a transaction. */
    public void finalSubmissionStored(UUID id) {
        if (sessions.completeAfterSubmission(id)) {
            publish(id, new SessionCompletedV1(id, sessions.find(id).orElseThrow().userId()));
        }
    }

    /** Call this inside a transaction. */
    public void finalSubmissionRejected(UUID id, String reason) {
        if (sessions.completeExpired(id, reason)) {
            log.warn("Session {} ended without a submission: {}", id, reason);
            publish(id, new SessionCompletedV1(id, sessions.find(id).orElseThrow().userId()));
        }
    }

    /** Runs in every instance, without a common lock: see {@link SessionStore#expireDue}. */
    @Scheduled(fixedDelay = 5_000)
    public void expireSessions() {
        transaction.executeWithoutResult(tx -> {
            for (Session s : sessions.expireDue(50)) {
                log.info("The time of session {} is over", s.id());
                publish(s.id(), new SessionExpiredV1(s.id(), s.userId(), s.mode().name(), s.challengeVersionId(),
                        s.stackProfile(), s.deadlineAt(), s.contestId()));
            }
        });
    }

    @Scheduled(fixedDelay = 60_000)
    void releaseForgottenPermits() {
        int released = sessions.releaseForgottenPermits();
        if (released > 0) {
            log.warn("{} sessions were waiting too long for their final submission", released);
        }
    }

    /** For other services, which check the owner themselves. */
    public Session get(UUID id) {
        return sessions.find(id).orElseThrow(SessionService::notFound);
    }

    public Session get(UUID id, UUID userId) {
        return sessions.findOfUser(id, userId).orElseThrow(SessionService::notFound);
    }

    public List<Session> list(UUID userId, UUID before, int max) {
        return sessions.listOfUser(userId, before, max);
    }

    public void end(UUID id, UUID userId) {
        boolean ended = Boolean.TRUE.equals(transaction.execute(tx -> {
            boolean changed = sessions.end(id, userId);
            if (changed) {
                publish(id, new SessionCompletedV1(id, userId));
            }
            return changed;
        }));
        if (!ended) {
            Session session = get(id, userId);   // 404 if it belongs to somebody else
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_NOT_ACTIVE", "Session is not active",
                    "The session is " + session.status() + ", so it cannot be ended.");
        }
    }

    /** Call this inside a transaction. */
    public void sandboxReady(UUID id) {
        if (sessions.activate(id)) {
            Session session = sessions.find(id).orElseThrow();
            publish(id, new SessionActivatedV1(id, session.userId(), session.startedAt()));
        }
    }

    /** The host of the workspace failed. Call this inside a transaction. */
    public void sandboxLost(UUID id, Instant lostAt) {
        if (sessions.stopClock(id, lostAt)) {
            log.warn("The workspace of session {} is moved. Its clock stands still since {}", id, lostAt);
        }
    }

    /** The workspace is back, and so is the lost time. Call this inside a transaction. */
    public void sandboxRestored(UUID id, long downtimeSeconds) {
        if (sessions.creditTime(id, downtimeSeconds)) {
            log.info("Session {} gets {} seconds back", id, downtimeSeconds);
        }
    }

    /** Call this inside a transaction. */
    public void fail(UUID id, String reason) {
        if (sessions.fail(id, reason)) {
            log.warn("Session {} failed: {}", id, reason);
            publish(id, new SessionFailedV1(id, sessions.find(id).orElseThrow().userId(), reason));
        }
    }

    /** If no answer comes for 3 minutes, tell the user instead of letting them wait forever. */
    @Scheduled(fixedRate = 10_000)
    @SchedulerLock(name = "stuck-sessions")
    void failStuckSessions() {
        for (UUID id : sessions.findStuck()) {
            transaction.executeWithoutResult(tx -> fail(id, "PROVISIONING_TIMEOUT"));
        }
    }

    private void publish(UUID sessionId, Record event) {
        outbox.add(Topics.SESSION_EVENTS, sessionId, "session", sessionId, event);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Session not found",
                "You have no session with this id.");
    }
}
