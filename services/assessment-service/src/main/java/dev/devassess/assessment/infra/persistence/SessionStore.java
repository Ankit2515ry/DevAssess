package dev.devassess.assessment.infra.persistence;

import dev.devassess.assessment.domain.Session;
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
    public void insert(Session session) {
        jdbc.sql("""
                INSERT INTO sessions (id, user_id, mode, challenge_slug, challenge_version_id, stack_profile,
                                      status, ai_policy)
                VALUES (:id, :userId, :mode, :slug, :versionId, :stack, 'PROVISIONING', :aiPolicy)
                """)
                .param("id", session.id()).param("userId", session.userId()).param("mode", session.mode().name())
                .param("slug", session.challengeSlug()).param("versionId", session.challengeVersionId())
                .param("stack", session.stackProfile()).param("aiPolicy", session.aiPolicy())
                .update();
    }

    public Optional<Session> find(UUID id) {
        return jdbc.sql("SELECT * FROM sessions WHERE id = :id").param("id", id).query(Session.class).optional();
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

    public boolean activate(UUID id) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'ACTIVE', started_at = now(), version = version + 1,
                       deadline_at = now() + time_limit_seconds * interval '1 second'
                WHERE id = :id AND status = 'PROVISIONING'
                """).param("id", id).update() == 1;
    }

    /** Practice only: timed sessions end through a submission. */
    public boolean end(UUID id, UUID userId) {
        return jdbc.sql("""
                UPDATE sessions SET status = 'COMPLETED', ended_at = now(), version = version + 1
                WHERE id = :id AND user_id = :userId AND status = 'ACTIVE' AND mode = 'PRACTICE'
                """).param("id", id).param("userId", userId).update() == 1;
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
