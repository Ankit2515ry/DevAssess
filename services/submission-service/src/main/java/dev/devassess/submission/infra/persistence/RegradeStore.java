package dev.devassess.submission.infra.persistence;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Orders to grade submissions again, and what came out (design 04 §14). */
@Repository
public class RegradeStore {

    /** @param changed submissions with another score than before */
    public record Regrade(UUID id, UUID challengeVersionId, String slug, String reason, UUID requestedBy,
            Instant requestedAt, int total, int done, int failed, int changed) {
    }

    public record Item(UUID regradeId, UUID submissionId, UUID sessionId, UUID userId, String status,
            Integer fromRevision, Integer toRevision, BigDecimal scoreBefore, BigDecimal scoreAfter,
            BigDecimal maxScore, String reason, UUID requestedBy, Instant requestedAt, Instant finishedAt) {
    }

    /** @param oldestRevision of the results that count now; null if nothing has a result */
    public record Version(UUID challengeVersionId, String slug, String stackProfile, int submissions,
            Integer oldestRevision) {
    }

    private static final String ITEMS = """
            SELECT i.*, s.session_id, s.user_id, s.max_score, r.reason, r.requested_by, r.requested_at
            FROM regrade_items i JOIN regrades r ON r.id = i.regrade_id JOIN submissions s ON s.id = i.submission_id
            """;

    private final JdbcClient jdbc;

    RegradeStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return false if the same request came before */
    public boolean insert(UUID id, UUID challengeVersionId, String reason, UUID requestedBy) {
        return jdbc.sql("""
                INSERT INTO regrades (id, challenge_version_id, reason, requested_by)
                VALUES (:id, :version, :reason, :by) ON CONFLICT DO NOTHING
                """).param("id", id).param("version", challengeVersionId, Types.OTHER).param("reason", reason)
                .param("by", requestedBy).update() == 1;
    }

    /** @return false if it is being graded again already */
    public boolean addOne(UUID regrade, UUID submission) {
        return add(regrade, "s.id = :filter", submission, null) == 1;
    }

    /** All submissions whose result is older than this revision, and those without a result. */
    public int addOutdated(UUID regrade, UUID challengeVersionId, int latestRevision) {
        return add(regrade, "s.challenge_version_id = :filter AND (s.status = 'FAILED' OR s.grader_revision < :latest)",
                challengeVersionId, latestRevision);
    }

    private int add(UUID regrade, String condition, UUID filter, Integer latest) {
        return jdbc.sql("""
                INSERT INTO regrade_items (regrade_id, submission_id, from_revision, score_before)
                SELECT :regrade, s.id, s.grader_revision, s.score FROM submissions s
                WHERE s.status IN ('GRADED','FAILED') AND s.archive_key IS NOT NULL AND
                """ + condition + " ON CONFLICT DO NOTHING")
                .param("regrade", regrade).param("filter", filter).param("latest", latest, Types.INTEGER).update();
    }

    /**
     * Takes the next one, but only a few at a time: people who submit now must not wait behind
     * hundreds of old submissions. The lock ends with the transaction.
     */
    public Optional<Item> nextWaiting(int maxRunning) {
        return jdbc.sql(ITEMS + """
                WHERE i.status = 'WAITING'
                  AND (SELECT count(*) FROM regrade_items WHERE status = 'RUNNING') < :max
                ORDER BY r.requested_at, i.submission_id LIMIT 1 FOR UPDATE OF i SKIP LOCKED
                """).param("max", maxRunning).query(Item.class).optional();
    }

    public void running(UUID submission, int revision) {
        jdbc.sql("""
                UPDATE regrade_items SET status = 'RUNNING', to_revision = :revision
                WHERE submission_id = :id AND status = 'WAITING'
                """).param("id", submission).param("revision", revision).update();
    }

    /** @param score null if it could not be graded. @return empty for an ordinary grading */
    public Optional<Item> finish(UUID submission, BigDecimal score) {
        Optional<Item> item = jdbc.sql(ITEMS + " WHERE i.submission_id = :id AND i.status IN ('WAITING','RUNNING')")
                .param("id", submission).query(Item.class).optional();
        item.ifPresent(i -> jdbc.sql("""
                UPDATE regrade_items SET status = :status, score_after = :score, finished_at = now()
                WHERE regrade_id = :regrade AND submission_id = :id
                """).param("status", score == null ? "FAILED" : "DONE").param("score", score, Types.NUMERIC)
                .param("regrade", i.regradeId()).param("id", submission).update());
        return item;
    }

    public List<Regrade> newest(int max) {
        return jdbc.sql("""
                SELECT r.*, count(*) FILTER (WHERE i.submission_id IS NOT NULL) AS total,
                       count(*) FILTER (WHERE i.status = 'DONE') AS done,
                       count(*) FILTER (WHERE i.status = 'FAILED') AS failed,
                       count(*) FILTER (WHERE i.status = 'DONE' AND i.score_after IS DISTINCT FROM i.score_before)
                            AS changed,
                       (SELECT job->>'challengeSlug' FROM grading_attempts a
                        WHERE a.submission_id = min(i.submission_id::text)::uuid LIMIT 1) AS slug
                FROM regrades r LEFT JOIN regrade_items i ON i.regrade_id = r.id
                GROUP BY r.id ORDER BY r.requested_at DESC LIMIT :max
                """).param("max", max).query(Regrade.class).list();
    }

    public List<Item> items(UUID regrade) {
        return jdbc.sql(ITEMS + " WHERE i.regrade_id = :id ORDER BY i.submission_id LIMIT 1000")
                .param("id", regrade).query(Item.class).list();
    }

    public List<Item> ofSubmission(UUID submission) {
        return jdbc.sql(ITEMS + " WHERE i.submission_id = :id ORDER BY r.requested_at DESC")
                .param("id", submission).query(Item.class).list();
    }

    /** What has been submitted, newest challenge version first. */
    public List<Version> versions() {
        return jdbc.sql("""
                SELECT s.challenge_version_id, min(s.stack_profile) AS stack_profile, count(*) AS submissions,
                       min(s.grader_revision) FILTER (WHERE s.status = 'GRADED') AS oldest_revision,
                       (SELECT job->>'challengeSlug' FROM grading_attempts a
                        WHERE a.submission_id = min(s.id::text)::uuid LIMIT 1) AS slug
                FROM submissions s WHERE s.archive_key IS NOT NULL
                GROUP BY s.challenge_version_id ORDER BY s.challenge_version_id DESC LIMIT 50
                """).query(Version.class).list();
    }
}
