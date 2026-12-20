package dev.devassess.leaderboard.infra.persistence;

import dev.devassess.leaderboard.domain.Contest;
import dev.devassess.leaderboard.domain.Standing;
import dev.devassess.platform.events.SubmissionAcceptedV1;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Results of submissions, and the ranking that follows from them. */
@Repository
public class StandingStore {

    /** @param attempts up to the best one */
    public record Cell(UUID userId, String label, BigDecimal points, int attempts) {
    }

    /**
     * The rules of the ranking. Window functions look at other rows of the same user and problem:
     *
     * <ul>
     * <li>"tries" knows the best points before each submission, so it sees which ones were no progress;
     * <li>"best" keeps the first submission that reached the most points. It costs the time since the
     *     start, and 5 minutes for each earlier submission without progress.
     * </ul>
     */
    private static final String BEST = """
            WITH results AS (
                SELECT s.user_id, s.submission_id, s.submitted_at, p.label,
                       round(s.score / s.max_score * p.points, 2) AS points
                FROM contest_submissions s
                JOIN contest_problems p USING (contest_id, challenge_version_id)
                WHERE s.contest_id = :contest AND s.state = 'GRADED' AND s.max_score > 0
                  AND s.submitted_at < :until AND (cast(:user AS uuid) IS NULL OR s.user_id = :user)
            ), tries AS (
                SELECT *, points > coalesce(max(points) OVER (one_problem ROWS BETWEEN UNBOUNDED PRECEDING
                                                              AND 1 PRECEDING), 0) AS progress
                FROM results
                WINDOW one_problem AS (PARTITION BY user_id, label ORDER BY submitted_at, submission_id)
            ), counted AS (
                SELECT *, row_number() OVER one_problem AS attempts,
                       count(*) FILTER (WHERE NOT progress) OVER one_problem AS wasted
                FROM tries
                WINDOW one_problem AS (PARTITION BY user_id, label ORDER BY submitted_at, submission_id)
            ), best AS (
                SELECT DISTINCT ON (user_id, label) user_id, label, points, attempts,
                       CASE WHEN points = 0 THEN 0
                            ELSE greatest(0, floor(extract(epoch FROM submitted_at - cast(:start AS timestamptz))))
                                 + 300 * wasted END AS penalty
                FROM counted ORDER BY user_id, label, points DESC, submitted_at, submission_id
            )
            """;

    private static final String RANKING = BEST + """
            , totals AS (SELECT user_id, sum(points) AS points, sum(penalty)::int AS penalty_seconds
                         FROM best GROUP BY user_id)
            SELECT user_id, rank() OVER (ORDER BY points DESC, penalty_seconds) AS rank, points, penalty_seconds
            FROM totals
            """;

    private final JdbcClient jdbc;

    StandingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Until the end of the transaction, nobody else changes the ranking of this contest. */
    public void lock(UUID contestId) {
        jdbc.sql("SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:id, 0))")
                .param("id", contestId.toString()).query(Integer.class).single();
    }

    public void accepted(SubmissionAcceptedV1 s) {
        jdbc.sql("""
                INSERT INTO contest_submissions (submission_id, contest_id, user_id, challenge_version_id, submitted_at)
                VALUES (:id, :contest, :user, :version, :at) ON CONFLICT DO NOTHING
                """).param("id", s.submissionId()).param("contest", s.contestId()).param("user", s.userId())
                .param("version", s.challengeVersionId()).param("at", ContestStore.utc(s.submittedAt())).update();
    }

    public void graded(UUID submissionId, BigDecimal score, BigDecimal maxScore) {
        jdbc.sql("""
                UPDATE contest_submissions SET state = 'GRADED', score = :score, max_score = :max
                WHERE submission_id = :id
                """).param("id", submissionId).param("score", score).param("max", maxScore).update();
    }

    /** It never gets a result, so nobody should wait for it. */
    public void failed(UUID submissionId) {
        jdbc.sql("UPDATE contest_submissions SET state = 'FAILED' WHERE submission_id = :id AND state = 'WAITING'")
                .param("id", submissionId).update();
    }

    /** @param until only submissions made before this time */
    public List<Standing> ranking(Contest contest, Instant until) {
        return ranking(contest, until, null).query(Standing.class).list();
    }

    /** The rank of the result is always 1: only this user is looked at. */
    public Optional<Standing> resultOf(Contest contest, Instant until, UUID user) {
        return ranking(contest, until, user).query(Standing.class).optional();
    }

    private JdbcClient.StatementSpec ranking(Contest contest, Instant until, UUID user) {
        return parameters(jdbc.sql(RANKING + " ORDER BY rank, user_id"), contest, until, user);
    }

    /** The points of some users for each problem. */
    public List<Cell> cells(Contest contest, Instant until, Collection<UUID> users) {
        return parameters(jdbc.sql(BEST + """
                SELECT user_id, label, points, attempts FROM best WHERE user_id = ANY(:users) ORDER BY label
                """), contest, until, null).param("users", users.toArray(UUID[]::new)).query(Cell.class).list();
    }

    private static JdbcClient.StatementSpec parameters(JdbcClient.StatementSpec query, Contest contest,
            Instant until, UUID user) {
        return query.param("contest", contest.id()).param("start", ContestStore.utc(contest.startsAt()))
                .param("until", ContestStore.utc(until)).param("user", user, java.sql.Types.OTHER);
    }

    public void closed(UUID contestId, int expected) {
        jdbc.sql("""
                INSERT INTO contest_results (contest_id, expected_submissions) VALUES (:id, :expected)
                ON CONFLICT DO NOTHING
                """).param("id", contestId).param("expected", expected).update();
    }

    /** Contests that can become final: every result is here, or we waited for 30 minutes. */
    public List<UUID> readyToFinalize() {
        return jdbc.sql("""
                SELECT r.contest_id FROM contest_results r JOIN contests c ON c.id = r.contest_id
                LEFT JOIN LATERAL (SELECT count(*) AS seen, count(*) FILTER (WHERE state = 'WAITING') AS waiting
                                   FROM contest_submissions s WHERE s.contest_id = r.contest_id) s ON true
                WHERE r.finalized_at IS NULL AND (r.closed_at < now() - interval '30 minutes'
                      OR s.seen >= r.expected_submissions AND s.waiting = 0)
                """).query(UUID.class).list();
    }

    /** @return false if somebody else was faster */
    public boolean markFinal(UUID contestId) {
        return jdbc.sql("""
                UPDATE contest_results SET finalized_at = now() WHERE contest_id = :id AND finalized_at IS NULL
                """).param("id", contestId).update() == 1;
    }

    /** Waits until no other result has come for some seconds. Only for contests that are final already. */
    public void recalculateSoon(UUID contestId) {
        jdbc.sql("""
                UPDATE contest_results SET recalculate_at = now() + interval '20 seconds'
                WHERE contest_id = :id AND finalized_at IS NOT NULL
                """).param("id", contestId).update();
    }

    public List<UUID> toRecalculate() {
        return jdbc.sql("SELECT contest_id FROM contest_results WHERE recalculate_at <= now()")
                .query(UUID.class).list();
    }

    /** @return false if somebody else was faster */
    public boolean markRecalculated(UUID contestId) {
        return jdbc.sql("""
                UPDATE contest_results SET recalculate_at = NULL WHERE contest_id = :id AND recalculate_at <= now()
                """).param("id", contestId).update() == 1;
    }

    public void removeFinal(UUID contestId) {
        jdbc.sql("DELETE FROM final_standings WHERE contest_id = :id").param("id", contestId).update();
    }

    public void saveFinal(UUID contestId, List<Standing> ranking) {
        for (Standing s : ranking) {
            jdbc.sql("INSERT INTO final_standings VALUES (:contest, :user, :rank, :points, :penalty)")
                    .param("contest", contestId).param("user", s.userId()).param("rank", s.rank())
                    .param("points", s.points()).param("penalty", s.penaltySeconds()).update();
        }
    }

    public List<Standing> finalRanking(UUID contestId) {
        return jdbc.sql("""
                SELECT user_id, rank, points, penalty_seconds FROM final_standings
                WHERE contest_id = :id ORDER BY rank, user_id
                """).param("id", contestId).query(Standing.class).list();
    }
}
