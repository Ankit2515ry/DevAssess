package dev.devassess.submission.infra.persistence;

import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.Score;
import dev.devassess.platform.events.GradingCompletedV1;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The runs of the graders for a submission, with their rules and results. */
@Repository
public class AttemptStore {

    /** All three are JSON. */
    public record Rules(String job, String expectedTests, String categories) {
    }

    public record Result(String outcome, String buildLog) {
    }

    public record TestRow(String testId, String displayName, ExpectedTest.Visibility visibility, String category,
            String status, long durationMs, String message) {
    }

    private final JdbcClient jdbc;

    AttemptStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID submission, int attempt, int graderRevision, Rules rules) {
        jdbc.sql("""
                INSERT INTO grading_attempts (submission_id, attempt, grader_revision, job, expected_tests, categories)
                VALUES (:id, :attempt, :revision, :job::jsonb, :expected::jsonb, :categories::jsonb)
                """).param("id", submission).param("attempt", attempt).param("revision", graderRevision)
                .param("job", rules.job()).param("expected", rules.expectedTests())
                .param("categories", rules.categories()).update();
    }

    /** The next attempt has the same rules; only the number in the job changes. */
    public void repeat(UUID submission, int failedAttempt) {
        jdbc.sql("""
                INSERT INTO grading_attempts (submission_id, attempt, grader_revision, job, expected_tests, categories)
                SELECT submission_id, attempt + 1, grader_revision, jsonb_set(job, '{attempt}', to_jsonb(attempt + 1)),
                       expected_tests, categories
                FROM grading_attempts WHERE submission_id = :id AND attempt = :attempt
                """).param("id", submission).param("attempt", failedAttempt).update();
    }

    public Rules rules(UUID submission, int attempt) {
        return jdbc.sql("""
                SELECT job::text, expected_tests::text, categories::text FROM grading_attempts
                WHERE submission_id = :id AND attempt = :attempt
                """).param("id", submission).param("attempt", attempt).query(Rules.class).single();
    }

    public void started(UUID submission, int attempt, String host) {
        jdbc.sql("""
                UPDATE grading_attempts SET started_at = coalesce(started_at, now()), grader_host = :host
                WHERE submission_id = :id AND attempt = :attempt
                """).param("id", submission).param("attempt", attempt).param("host", host).update();
    }

    public void infrastructureFailed(UUID submission, int attempt) {
        jdbc.sql("""
                UPDATE grading_attempts SET outcome = 'INFRA_FAILED', finished_at = now()
                WHERE submission_id = :id AND attempt = :attempt
                """).param("id", submission).param("attempt", attempt).update();
    }

    public void finished(GradingCompletedV1 result, List<ExpectedTest> expected, Score score) {
        jdbc.sql("""
                UPDATE grading_attempts SET outcome = :outcome, build_log = :buildLog, grader_host = :host,
                       image_digest = :image, worker_version = :version, log_key = :logKey, finished_at = now(), score = :score, max_score = :max
                WHERE submission_id = :id AND attempt = :attempt
                """).param("outcome", result.outcome()).param("buildLog", text(result.buildLog()))
                .param("host", result.graderHost()).param("image", result.imageDigest())
                .param("version", result.workerVersion()).param("logKey", result.logKey())
                .param("score", score.total()).param("max", score.max())
                .param("id", result.submissionId()).param("attempt", result.attempt()).update();
        for (ExpectedTest test : expected) {
            var found = result.tests().stream().filter(t -> t.id().equals(test.id())).findFirst();
            jdbc.sql("""
                    INSERT INTO submission_test_results (submission_id, attempt, test_id, display_name, visibility,
                                                         category, weight, status, duration_ms, message)
                    VALUES (:id, :attempt, :test, :name, :visibility, :category, :weight, :status, :ms, :message)
                    """).param("id", result.submissionId()).param("attempt", result.attempt())
                    .param("test", test.id()).param("name", test.displayName())
                    .param("visibility", test.visibility().name()).param("category", test.category())
                    .param("weight", test.weight())
                    .param("status", found.map(GradingCompletedV1.Test::status).orElse("MISSING"))
                    .param("ms", found.map(GradingCompletedV1.Test::durationMs).orElse(0L))
                    .param("message", text(found.map(GradingCompletedV1.Test::message).orElse(null))).update();
        }
    }

    /** PostgreSQL cannot store the character 0, and the output of a program can contain it. */
    private static String text(String value) {
        return value == null ? null : value.replace("\0", "");
    }

    public Optional<Result> result(UUID submission, int attempt) {
        return jdbc.sql("""
                SELECT outcome, build_log FROM grading_attempts WHERE submission_id = :id AND attempt = :attempt
                """).param("id", submission).param("attempt", attempt).query(Result.class).optional();
    }

    /** @param outcome null while it runs */
    public record Attempt(int attempt, int graderRevision, String outcome, BigDecimal score, BigDecimal maxScore,
            String workerVersion, Instant startedAt, Instant finishedAt) {
    }

    /** Newest first. */
    public List<Attempt> history(UUID submission) {
        return jdbc.sql("""
                SELECT attempt, grader_revision, outcome, score, max_score, worker_version, started_at, finished_at
                FROM grading_attempts WHERE submission_id = :id ORDER BY attempt DESC
                """).param("id", submission).query(Attempt.class).list();
    }

    /** For reviewers, with the canaries. */
    public List<TestRow> allTests(UUID submission, int attempt) {
        return jdbc.sql("""
                SELECT test_id, display_name, visibility, category, status, duration_ms, message
                FROM submission_test_results WHERE submission_id = :id AND attempt = :attempt
                ORDER BY visibility, category, test_id
                """).param("id", submission).param("attempt", attempt).query(TestRow.class).list();
    }

    /** Without the canaries: nobody outside should know that they exist. */
    public List<TestRow> tests(UUID submission, int attempt) {
        return jdbc.sql("""
                SELECT test_id, display_name, visibility, category, status, duration_ms, message
                FROM submission_test_results
                WHERE submission_id = :id AND attempt = :attempt AND visibility <> 'CANARY'
                ORDER BY visibility DESC, category, test_id
                """).param("id", submission).param("attempt", attempt).query(TestRow.class).list();
    }
}
