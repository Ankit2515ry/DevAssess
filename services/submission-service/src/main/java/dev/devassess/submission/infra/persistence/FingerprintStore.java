package dev.devassess.submission.infra.persistence;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class FingerprintStore {

    public record Other(UUID submissionId, UUID sessionId, UUID userId, Set<Long> hashes) {
    }

    private final JdbcClient jdbc;

    FingerprintStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A contest submission that was not looked at yet. Locked until the end of the transaction. */
    public Optional<UUID> next() {
        return jdbc.sql("""
                SELECT s.id FROM submissions s
                WHERE s.contest_id IS NOT NULL AND s.status = 'GRADED'
                  AND NOT EXISTS (SELECT 1 FROM submission_fingerprints f WHERE f.submission_id = s.id)
                ORDER BY s.id LIMIT 1 FOR UPDATE SKIP LOCKED
                """).query(UUID.class).optional();
    }

    public void save(UUID submission, Set<Long> hashes) {
        jdbc.sql("INSERT INTO submission_fingerprints VALUES (:id, :hashes) ON CONFLICT DO NOTHING")
                .param("id", submission).param("hashes", hashes.toArray(Long[]::new)).update();
    }

    public Set<Long> find(UUID submission) {
        return jdbc.sql("SELECT hashes FROM submission_fingerprints WHERE submission_id = :id")
                .param("id", submission).query((row, n) -> set(row.getArray(1))).optional().orElse(Set.of());
    }

    /** Submissions of other people for the same problem in the same contest. */
    public List<Other> others(UUID submission) {
        return jdbc.sql("""
                SELECT o.id, o.session_id, o.user_id, f.hashes
                FROM submissions s
                JOIN submissions o ON o.contest_id = s.contest_id AND o.challenge_version_id = s.challenge_version_id
                     AND o.user_id <> s.user_id
                JOIN submission_fingerprints f ON f.submission_id = o.id
                WHERE s.id = :id AND cardinality(f.hashes) > 0
                """).param("id", submission).query((row, n) -> new Other(row.getObject(1, UUID.class),
                        row.getObject(2, UUID.class), row.getObject(3, UUID.class), set(row.getArray(4)))).list();
    }

    private static Set<Long> set(java.sql.Array array) throws SQLException {
        return new TreeSet<>(new ArrayList<>(List.of((Long[]) array.getArray())));
    }
}
