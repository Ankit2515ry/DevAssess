package dev.devassess.assessment.infra.persistence;

import dev.devassess.assessment.domain.Session;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Each status change is one UPDATE that also checks the old status (ADR-020). If two requests come
 * at the same moment, only one of them changes a row. There is no gap between "check" and "change".
 */
@Repository
public class SessionStore {

    private final JdbcClient jdbc;

    SessionStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Throws DuplicateKeyException if the user already has an open session for this challenge. */
    public void insert(Session session, UUID idempotencyKey) {
        jdbc.sql("""
                INSERT INTO sessions (id, user_id, mode, challenge_slug, challenge_version_id, stack_profile,
                                      status, ai_policy, time_limit_seconds, idempotency_key, contest_id, contest_slug,
                                      rules_accepted_at)
                VALUES (:id, :userId, :mode, :slug, :versionId, :stack, 'PROVISIONING', :aiPolicy, :limit, :key,
                        :contestId, :contestSlug, CASE WHEN :recorded THEN now() END)
                """)
                .param("id", session.id()).param("userId", session.userId()).param("mode", session.mode().name())
                .param("slug", session.challengeSlug()).param("versionId", session.challengeVersionId())
                .param("stack", session.stackProfile()).param("aiPolicy", session.aiPolicy())
                .param("limit", session.timeLimitSeconds(), java.sql.Types.INTEGER)
                .param("key", idempotencyKey, java.sql.Types.OTHER)
                .param("contestId", session.contestId(), java.sql.Types.OTHER)
                .param("contestSlug", session.contestSlug(), java.sql.Types.VARCHAR)
                .param("recorded", session.recorded())
                .update();
    }

    public Optional<Session> find(UUID id) {
        return jdbc.sql("SELECT * FROM sessions WHERE id = :id").param("id", id).query(Session.class).optional();
    }

    public Optional<Session> findByKey(UUID userId, UUID idempotencyKey) {
        return jdbc.sql("SELECT * FROM sessions WHERE user_id = :user AND idempotency_key = :key")
                .param("user", userId).param("key", idempotencyKey).query(Session.class).optional();
    }

    public Optional<Session> findOfUser(UUID id, UUID userId) {
        return find(id).filter(session -> session.userId().equals(userId));
    }

    /** Newest first. */
    public List<Session> listOfUser(UUID userId, UUID before, int max) {
        return jdbc.sql("""
                SELECT * FROM sessions
                WHERE user_id = :userId AND (cast(:before AS uuid) IS NULL OR id < :before)
                ORDER BY id DESC LIMIT :max
                """).param("userId", userId).param("before", before, java.sql.Types.OTHER).param("max", max)
                .query(Session.class).list();
    }

    /** The clock starts now. In a contest, its end is also the end of the session: least() ignores a null. */
    public boolean activate(UUID id) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'ACTIVE', started_at = now(), version = version + 1,
                       deadline_at = least(now() + time_limit_seconds * interval '1 second',
                                           (SELECT ends_at FROM contests c WHERE c.id = contest_id))
                WHERE id = :id AND status = 'PROVISIONING'
                """).param("id", id).update() == 1;
    }

    /** @param lostAt from then on, the candidate could not work */
    public boolean stopClock(UUID id, Instant lostAt) {
        return jdbc.sql("""
                UPDATE sessions SET sandbox_lost_at = :lostAt, version = version + 1
                WHERE id = :id AND status IN ('ACTIVE','SUBMITTING') AND sandbox_lost_at IS NULL
                """).param("id", id).param("lostAt", lostAt.atOffset(ZoneOffset.UTC)).update() == 1;
    }

    /** Starts the clock again. A deadline moves by the lost time; practice sessions have none. */
    public boolean creditTime(UUID id, long seconds) {
        return jdbc.sql("""
                UPDATE sessions SET sandbox_lost_at = NULL, version = version + 1,
                       time_credit_seconds = time_credit_seconds + CASE WHEN deadline_at IS NULL THEN 0 ELSE :seconds END,
                       deadline_at = deadline_at + :seconds * interval '1 second'
                WHERE id = :id AND status IN ('ACTIVE','SUBMITTING')
                """).param("id", id).param("seconds", seconds).update() == 1;
    }

    /** Practice only: timed sessions end through a submission. */
    public boolean end(UUID id, UUID userId) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'COMPLETED', ended_at = now(), version = version + 1
                WHERE id = :id AND user_id = :userId AND status = 'ACTIVE' AND mode = 'PRACTICE'
                """).param("id", id).param("userId", userId).update() == 1;
    }

    /** The same permit can be asked for again, for example after a lost answer. */
    public boolean permitFinal(UUID id, UUID userId, UUID permit) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'SUBMITTING', submission_permit = :permit, submitting_since = now(),
                       version = version + 1
                WHERE id = :id AND user_id = :userId AND mode <> 'PRACTICE'
                  AND (status = 'ACTIVE' OR status = 'SUBMITTING' AND submission_permit = :permit)
                """).param("id", id).param("userId", userId).param("permit", permit).update() == 1;
    }

    /** The submission did not work, so the candidate can go on. */
    public boolean releasePermit(UUID id, UUID permit) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'ACTIVE', submission_permit = NULL, submitting_since = NULL,
                       version = version + 1
                WHERE id = :id AND status = 'SUBMITTING' AND submission_permit = :permit
                """).param("id", id).param("permit", permit).update() == 1;
    }

    /**
     * submission-service got a permit and was never heard of again. Its own reconciler needs at
     * most some minutes, so after 15 minutes nothing can be in progress any more.
     */
    public int releaseForgottenPermits() {
        return jdbc.sql("""
                UPDATE sessions SET status = 'ACTIVE', submission_permit = NULL, submitting_since = NULL,
                       version = version + 1
                WHERE status = 'SUBMITTING' AND submitting_since < now() - interval '15 minutes'
                """).update();
    }

    /**
     * Takes sessions whose time is over. SKIP LOCKED: several instances can do this at the same
     * moment, and each session goes to exactly one of them. The 10 seconds cover a last save that
     * is still on its way. While the workspace is moved to another host, the clock stands still, but
     * not for longer than 15 minutes: then something is really broken.
     */
    public List<Session> expireDue(int max) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'EXPIRING', version = version + 1
                WHERE id IN (SELECT id FROM sessions
                             WHERE status = 'ACTIVE' AND deadline_at < now() - interval '10 seconds'
                               AND (sandbox_lost_at IS NULL OR sandbox_lost_at < now() - interval '15 minutes')
                             ORDER BY deadline_at LIMIT :max FOR UPDATE SKIP LOCKED)
                RETURNING *
                """).param("max", max).query(Session.class).list();
    }

    /** The final submission is stored. */
    public boolean completeAfterSubmission(UUID id) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'COMPLETED', ended_at = now(), version = version + 1
                WHERE id = :id AND mode <> 'PRACTICE' AND status IN ('ACTIVE','SUBMITTING','EXPIRING')
                """).param("id", id).update() == 1;
    }

    /** Nothing could be submitted after the deadline, for example because the sandbox was lost. */
    public boolean completeExpired(UUID id, String reason) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'COMPLETED', ended_at = now(), failure_reason = :reason,
                       version = version + 1
                WHERE id = :id AND status = 'EXPIRING'
                """).param("id", id).param("reason", reason).update() == 1;
    }

    public boolean fail(UUID id, String reason) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'FAILED', failure_reason = :reason, ended_at = now(),
                       version = version + 1
                WHERE id = :id AND status IN ('PROVISIONING','ACTIVE')
                """).param("id", id).param("reason", reason).update() == 1;
    }

    public List<UUID> findStuck() {
        return jdbc.sql("""
                SELECT id FROM sessions
                WHERE status = 'PROVISIONING' AND created_at < now() - interval '3 minutes' LIMIT 100
                """).query(UUID.class).list();
    }
}
