package dev.devassess.submission.infra.persistence;

import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.infra.clients.WorkspaceClient.Snapshot;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Each status change is one UPDATE that also checks the old status (ADR-020).
 *
 * <p>next_attempt_at says when the reconciler has to look at a submission that is not finished.
 * Every step moves it, so whatever crashes, somebody comes back to the submission.
 */
@Repository
public class SubmissionStore {

    private static final String COLUMNS = """
            id, session_id, user_id, challenge_version_id, stack_profile, kind, source, status, phase,
            failure_reason, idempotency_key, current_attempt, score, max_score,
            category_scores::text AS category_scores, ignored_files, integrity_flags, submitted_at, graded_at,
            contest_id, result_attempt, first_attempt, grader_revision
            """;

    private static final RowMapper<Submission> ROWS = rows();

    private final JdbcClient jdbc;

    SubmissionStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param wait how long the caller itself works on it
     * @return false if the key was used before, or if the session already has its final submission
     */
    public boolean insert(Submission s, Duration wait) {
        return jdbc.sql("""
                INSERT INTO submissions (id, session_id, user_id, challenge_version_id, stack_profile, kind, source,
                                         status, idempotency_key, contest_id, next_attempt_at)
                VALUES (:id, :session, :user, :version, :stack, :kind, :source, 'SNAPSHOTTING', :key, :contest,
                        now() + :wait * interval '1 second')
                ON CONFLICT DO NOTHING
                """).param("id", s.id()).param("session", s.sessionId()).param("user", s.userId())
                .param("version", s.challengeVersionId()).param("stack", s.stackProfile())
                .param("kind", s.kind().name()).param("source", s.source().name())
                .param("key", s.idempotencyKey(), Types.OTHER).param("contest", s.contestId(), Types.OTHER)
                .param("wait", wait.toSeconds()).update() == 1;
    }

    public Optional<Submission> find(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM submissions WHERE id = :id").param("id", id)
                .query(ROWS).optional();
    }

    public Optional<Submission> findByKey(UUID userId, UUID key) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM submissions WHERE user_id = :user AND idempotency_key = :key")
                .param("user", userId).param("key", key).query(ROWS).optional();
    }

    /** Newest first. */
    public List<Submission> listOfSession(UUID sessionId, UUID userId) {
        return jdbc.sql("SELECT " + COLUMNS + """
                 FROM submissions WHERE session_id = :session AND user_id = :user ORDER BY id DESC LIMIT 100
                """).param("session", sessionId).param("user", userId).query(ROWS).list();
    }

    /**
     * @param snapshotting their files are being packed
     * @param oldestSeconds how long the oldest unfinished submission has waited; null if there is none
     * @param gradedLastHour including rejected ones
     * @param failedLastDay not graded because of a problem on our side
     */
    public record Queue(int snapshotting, int queued, int running, Long oldestSeconds, int gradedLastHour,
            int failedLastDay) {
    }

    public Queue queue() {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE status = 'SNAPSHOTTING') AS snapshotting,
                       count(*) FILTER (WHERE status = 'QUEUED') AS queued,
                       count(*) FILTER (WHERE status = 'RUNNING') AS running,
                       cast(extract(epoch FROM now() - min(submitted_at)
                            FILTER (WHERE status IN ('SNAPSHOTTING','QUEUED','RUNNING'))) AS bigint) AS oldest_seconds,
                       count(*) FILTER (WHERE graded_at > now() - interval '1 hour') AS graded_last_hour,
                       count(*) FILTER (WHERE status = 'FAILED' AND submitted_at > now() - interval '1 day')
                            AS failed_last_day
                FROM submissions
                """).query(Queue.class).single();
    }

    public int countUnfinished(UUID sessionId) {
        return jdbc.sql("""
                SELECT count(*) FROM submissions
                WHERE session_id = :session AND status IN ('SNAPSHOTTING','QUEUED','RUNNING')
                """).param("session", sessionId).query(Integer.class).single();
    }

    /**
     * Takes the next submission that waited too long. SKIP LOCKED lets several instances do this
     * together. If this instance crashes, the submission is due again after the pause.
     */
    public Optional<Submission> claimDue(Duration pause) {
        return jdbc.sql("""
                UPDATE submissions SET next_attempt_at = now() + :pause * interval '1 second'
                WHERE id = (SELECT id FROM submissions
                            WHERE status IN ('SNAPSHOTTING','QUEUED','RUNNING') AND next_attempt_at <= now()
                            ORDER BY next_attempt_at LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING
                """ + COLUMNS).param("pause", pause.toSeconds()).query(ROWS).optional();
    }

    public void lookAgainIn(UUID id, Duration pause) {
        jdbc.sql("UPDATE submissions SET next_attempt_at = now() + :pause * interval '1 second' WHERE id = :id")
                .param("id", id).param("pause", pause.toSeconds()).update();
    }

    public boolean queued(UUID id, Snapshot archive, int graderRevision, Duration resendAfter) {
        return jdbc.sql("""
                UPDATE submissions SET status = 'QUEUED', archive_key = :key, archive_sha256 = :sha,
                       archive_bytes = :bytes, grader_revision = :revision, version = version + 1,
                       next_attempt_at = now() + :resend * interval '1 second'
                WHERE id = :id AND status = 'SNAPSHOTTING'
                """).param("id", id).param("key", archive.key()).param("sha", archive.sha256())
                .param("bytes", archive.bytes()).param("revision", graderRevision)
                .param("resend", resendAfter.toSeconds()).update() == 1;
    }

    public boolean rejected(UUID id, String reason) {
        return jdbc.sql("""
                UPDATE submissions SET status = 'REJECTED', failure_reason = :reason, version = version + 1
                WHERE id = :id AND status = 'SNAPSHOTTING'
                """).param("id", id).param("reason", reason).update() == 1;
    }

    /** Also for the second phase of a submission that is already RUNNING. */
    public boolean running(UUID id, int attempt, String phase, Duration patience) {
        return jdbc.sql("""
                UPDATE submissions SET status = 'RUNNING', phase = :phase, version = version + 1,
                       next_attempt_at = now() + :patience * interval '1 second'
                WHERE id = :id AND current_attempt = :attempt AND status IN ('QUEUED','RUNNING')
                """).param("id", id).param("attempt", attempt).param("phase", phase)
                .param("patience", patience.toSeconds()).update() == 1;
    }

    /** Only the first result of an attempt counts, because Kafka can deliver a job twice. */
    public boolean graded(UUID id, int attempt, BigDecimal score, BigDecimal max, String categories,
            List<String> ignoredFiles, List<String> integrityFlags) {
        return jdbc.sql("""
                UPDATE submissions SET status = 'GRADED', phase = NULL, score = :score, max_score = :max,
                       category_scores = :categories::jsonb, ignored_files = :ignored, integrity_flags = :flags,
                       graded_at = now(), result_attempt = :attempt, version = version + 1,
                       grader_revision = (SELECT a.grader_revision FROM grading_attempts a
                                          WHERE a.submission_id = submissions.id AND a.attempt = :attempt)
                WHERE id = :id AND current_attempt = :attempt AND status IN ('QUEUED','RUNNING')
                """).param("id", id).param("attempt", attempt).param("score", score).param("max", max)
                .param("categories", categories).param("ignored", ignoredFiles.toArray(String[]::new))
                .param("flags", integrityFlags.toArray(String[]::new)).update() == 1;
    }

    /** Our platform failed. The reconciler sends the new attempt when the pause is over. */
    public boolean nextAttempt(UUID id, int failedAttempt, Duration pause) {
        return jdbc.sql("""
                UPDATE submissions SET status = 'QUEUED', phase = NULL, current_attempt = current_attempt + 1,
                       next_attempt_at = now() + :pause * interval '1 second', version = version + 1
                WHERE id = :id AND current_attempt = :attempt AND status IN ('QUEUED','RUNNING')
                """).param("id", id).param("attempt", failedAttempt).param("pause", pause.toSeconds()).update() == 1;
    }

    public boolean failed(UUID id, int attempt, String reason) {
        return jdbc.sql("""
                UPDATE submissions SET status = 'FAILED', phase = NULL, failure_reason = :reason,
                       version = version + 1
                WHERE id = :id AND current_attempt = :attempt AND status IN ('QUEUED','RUNNING')
                """).param("id", id).param("attempt", attempt).param("reason", reason).update() == 1;
    }

    /** A finished submission goes back to the graders. @return the number of the new attempt */
    public Optional<Integer> gradeAgain(UUID id, Duration resendAfter) {
        return jdbc.sql("""
                UPDATE submissions SET status = 'QUEUED', phase = NULL, failure_reason = NULL,
                       current_attempt = current_attempt + 1, first_attempt = current_attempt + 1,
                       next_attempt_at = now() + :resend * interval '1 second', version = version + 1
                WHERE id = :id AND status IN ('GRADED','FAILED') AND archive_key IS NOT NULL
                RETURNING current_attempt
                """).param("id", id).param("resend", resendAfter.toSeconds()).query(Integer.class).optional();
    }

    /** Grading again did not work, so the old result counts as before. */
    public boolean keepOldResult(UUID id, int attempt) {
        return jdbc.sql("""
                UPDATE submissions SET phase = NULL, version = version + 1,
                       status = CASE WHEN result_attempt IS NULL THEN 'FAILED' ELSE 'GRADED' END,
                       failure_reason = CASE WHEN result_attempt IS NULL THEN 'GRADING_FAILED' END
                WHERE id = :id AND current_attempt = :attempt AND status IN ('QUEUED','RUNNING')
                """).param("id", id).param("attempt", attempt).update() == 1;
    }

    /** For reviewers. Newest first. */
    public List<Submission> listOfSession(UUID sessionId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM submissions WHERE session_id = :id ORDER BY id DESC LIMIT 100")
                .param("id", sessionId).query(ROWS).list();
    }

    /** @param score the best one. @param integrityReview somebody changed the results of the tests */
    public record SessionResult(UUID sessionId, int submissions, BigDecimal score, BigDecimal maxScore,
            boolean integrityReview) {
    }

    public List<SessionResult> results(Collection<UUID> sessions) {
        return jdbc.sql("""
                SELECT session_id, count(*) AS submissions, max(score) AS score, max(max_score) AS max_score,
                       bool_or('INTEGRITY_REVIEW' = ANY(integrity_flags)) AS integrity_review
                FROM submissions WHERE session_id = ANY(:ids) AND status <> 'REJECTED' GROUP BY session_id
                """).param("ids", sessions.toArray(UUID[]::new)).query(SessionResult.class).list();
    }

    /** The usual mapping by name, plus: an array of PostgreSQL becomes a List. */
    private static RowMapper<Submission> rows() {
        var conversions = new DefaultConversionService();
        conversions.addConverter(Array.class, List.class, array -> {
            try {
                return List.of((Object[]) array.getArray());
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        });
        return DataClassRowMapper.newInstance(Submission.class, conversions);
    }
}
