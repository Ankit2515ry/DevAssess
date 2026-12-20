package dev.devassess.leaderboard.infra.persistence;

import dev.devassess.leaderboard.domain.Contest;
import dev.devassess.platform.events.ContestScheduledV1;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Our copy of what the other services know about contests and people. */
@Repository
public class ContestStore {

    public record Problem(String label, int points) {
    }

    private static final String CONTEST = """
            SELECT c.*, EXISTS (SELECT 1 FROM contest_results r
                                WHERE r.contest_id = c.id AND r.finalized_at IS NOT NULL) AS finalized
            FROM contests c""";

    private final JdbcClient jdbc;

    ContestStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void save(ContestScheduledV1 c) {
        jdbc.sql("""
                INSERT INTO contests (id, slug, title, starts_at, freeze_at, ends_at)
                VALUES (:id, :slug, :title, :start, :freeze, :end) ON CONFLICT DO NOTHING
                """).param("id", c.contestId()).param("slug", c.slug()).param("title", c.title())
                .param("start", utc(c.startsAt()))
                .param("freeze", c.freezeAt() == null ? null : utc(c.freezeAt()),
                        java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .param("end", utc(c.endsAt())).update();
        for (ContestScheduledV1.Problem p : c.problems()) {
            jdbc.sql("INSERT INTO contest_problems VALUES (:contest, :version, :label, :points) ON CONFLICT DO NOTHING")
                    .param("contest", c.contestId()).param("version", p.challengeVersionId())
                    .param("label", p.label()).param("points", p.points()).update();
        }
    }

    public Optional<Contest> find(String slug) {
        return jdbc.sql(CONTEST + " WHERE c.slug = :slug").param("slug", slug).query(Contest.class).optional();
    }

    public Optional<Contest> find(UUID id) {
        return jdbc.sql(CONTEST + " WHERE c.id = :id").param("id", id).query(Contest.class).optional();
    }

    /** Contests whose ranking can still change. */
    public List<Contest> unfinished() {
        return jdbc.sql("SELECT * FROM (" + CONTEST + """
                ) c WHERE NOT finalized AND starts_at <= now() AND ends_at > now() - interval '1 day'
                """).query(Contest.class).list();
    }

    public List<Problem> problems(UUID contestId) {
        return jdbc.sql("SELECT label, points FROM contest_problems WHERE contest_id = :id ORDER BY label")
                .param("id", contestId).query(Problem.class).list();
    }

    public void savePlayer(UUID userId, String name) {
        jdbc.sql("""
                INSERT INTO players VALUES (:id, :name)
                ON CONFLICT (user_id) DO UPDATE SET display_name = excluded.display_name
                """).param("id", userId).param("name", name).update();
    }

    public Map<UUID, String> names(Collection<UUID> users) {
        Map<UUID, String> names = new HashMap<>();
        jdbc.sql("SELECT user_id, display_name FROM players WHERE user_id = ANY(:users)")
                .param("users", users.toArray(UUID[]::new))
                .query(rs -> {
                    names.put(rs.getObject(1, UUID.class), rs.getString(2));
                });
        return names;
    }

    static OffsetDateTime utc(Instant time) {
        return time.atOffset(ZoneOffset.UTC);
    }
}
