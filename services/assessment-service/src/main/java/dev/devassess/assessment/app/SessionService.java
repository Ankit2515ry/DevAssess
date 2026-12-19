package dev.devassess.assessment.app;

import dev.devassess.assessment.domain.Session;
import dev.devassess.assessment.domain.SessionMode;
import dev.devassess.assessment.domain.SessionStatus;
import dev.devassess.assessment.infra.clients.ChallengeClient;
import dev.devassess.assessment.infra.clients.ChallengeClient.LaunchSpec;
import dev.devassess.assessment.infra.persistence.SessionStore;
import dev.devassess.platform.events.SessionActivatedV1;
import dev.devassess.platform.events.SessionCompletedV1;
import dev.devassess.platform.events.SessionCreatedV1;
import dev.devassess.platform.events.SessionFailedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/** Every change of a session and its event are stored in one transaction. */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);

    private final SessionStore sessions;
    private final ChallengeClient challenges;
    private final Outbox outbox;
    private final TransactionOperations transaction;

    SessionService(SessionStore sessions, ChallengeClient challenges, Outbox outbox,
            TransactionOperations transaction) {
        this.sessions = sessions;
        this.challenges = challenges;
        this.outbox = outbox;
        this.transaction = transaction;
    }

    public Session start(UUID userId, String challengeSlug, String stackProfile, SessionMode mode) {
        if (mode != SessionMode.PRACTICE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MODE_NOT_AVAILABLE", "Mode not available",
                    "Only PRACTICE sessions are possible at the moment.");
        }
        LaunchSpec spec = launchSpec(challengeSlug, stackProfile);   // before the transaction: it is slow
        UUID id = UuidV7.create();
        Session session = new Session(id, userId, mode, challengeSlug, spec.challengeVersionId(),
                spec.stackProfile(), SessionStatus.PROVISIONING, null, spec.aiPolicy(), Instant.now(),
                null, null, null);
        try {
            transaction.executeWithoutResult(tx -> {
                sessions.insert(session);
                publish(id, new SessionCreatedV1(id, userId, mode.name(), spec.challengeVersionId(),
                        spec.stackProfile(), spec.imageDigest(), spec.reservationMb(), spec.limitMb(),
                        spec.starterKey(), spec.starterSha256(), spec.visibleTestCommand()));
            });
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_ALREADY_OPEN", "Session already open",
                    "You have an open session for this challenge. Continue or end it first.");
        }
        return session;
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

    private LaunchSpec launchSpec(String slug, String stackProfile) {
        try {
            return challenges.launchSpec(slug, stackProfile);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND", "Challenge not found",
                    "There is no published challenge with this slug and stack.");
        } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
            log.warn("challenge-service did not answer: {}", e.toString());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Service Unavailable",
                    "The service is not available right now. Please try again soon.");
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Session not found",
                "You have no session with this id.");
    }
}
