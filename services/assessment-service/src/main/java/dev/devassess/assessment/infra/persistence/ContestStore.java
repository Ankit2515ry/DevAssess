package dev.devassess.assessment.infra.persistence;

import dev.devassess.assessment.domain.Contest;
import dev.devassess.assessment.domain.ContestStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Like {@link SessionStore}: a status changes in one UPDATE that also checks the old status. */
@Repository
public class ContestStore {

    /** A contest together with what one user sees of it. */
    public record ContestView(Contest contest, int participants, boolean registered) {
    }

    private final JdbcClient jdbc;

    ContestStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Throws DuplicateKeyException if the slug is taken. */
    public void insert(Contest c, List<Contest.Problem> problems, UUID createdBy) {
        jdbc.sql("""
                INSERT INTO contests (id, slug, title, starts_at, ends_at, freeze_at, status, max_participants, created_by)
                VALUES (:id, :slug, :title, :startsAt, :endsAt, :freezeAt, :status, :max, :by)
                """)
                .param("id", c.id()).param("slug", c.slug()).param("title", c.title())
                .param("startsAt", utc(c.startsAt())).param("endsAt", utc(c.endsAt()))
                .param("freezeAt", utc(c.freezeAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("status", c.status().name()).param("max", c.maxParticipants(), Types.INTEGER)
                .param("by", createdBy).update();
        for (Contest.Problem p : problems) {
            jdbc.sql("""
                    INSERT INTO contest_problems (contest_id, challenge_version_id, challenge_slug, title, stacks,
                                                  label, points)
                    VALUES (:contest, :version, :slug, :title, :stacks, :label, :points)
                    """)
                    .param("contest", c.id()).param("version", p.challengeVersionId())
                    .param("slug", p.challengeSlug()).param("title", p.title())
                    .param("stacks", p.stacks().toArray(String[]::new)).param("label", p.label())
                    .param("points", p.points()).update();
        }
    }

    /** The newest first. */
    public List<ContestView> list(UUID userId, int max) {
        return jdbc.sql(VIEW + " ORDER BY c.starts_at DESC, c.id LIMIT :max").param("user", userId)
                .param("max", max).query(ContestStore::view).list();
    }

    public Optional<ContestView> find(String slug, UUID userId) {
        return jdbc.sql(VIEW + " WHERE c.slug = :slug").param("user", userId).param("slug", slug)
                .query(ContestStore::view).optional();
    }

    public Optional<ContestView> find(UUID id, UUID userId) {
        return jdbc.sql(VIEW + " WHERE c.id = :id").param("user", userId).param("id", id)
                .query(ContestStore::view).optional();
    }

    private static final String VIEW = """
            SELECT c.*, (SELECT count(*) FROM contest_registrations r WHERE r.contest_id = c.id) AS participants,
                   EXISTS (SELECT 1 FROM contest_registrations r
                           WHERE r.contest_id = c.id AND r.user_id = :user) AS registered
            FROM contests c""";

    public List<Contest.Problem> problems(UUID contestId) {
        return jdbc.sql("SELECT * FROM contest_problems WHERE contest_id = :id ORDER BY label").param("id", contestId)
                .query((rs, n) -> new Contest.Problem(rs.getObject("challenge_version_id", UUID.class),
                        rs.getString("challenge_slug"), rs.getString("title"),
                        List.of((String[]) rs.getArray("stacks").getArray()), rs.getString("label"),
                        rs.getInt("points"))).list();
    }

    /** @return challenge version -> the session that the user can continue */
    public Map<UUID, UUID> openSessions(UUID contestId, UUID userId) {
        Map<UUID, UUID> found = new HashMap<>();
        jdbc.sql("""
                SELECT challenge_version_id, id FROM sessions
                WHERE contest_id = :contest AND user_id = :user
                  AND status IN ('PROVISIONING','ACTIVE','SUBMITTING','EXPIRING')
                """).param("contest", contestId).param("user", userId)
                .query(rs -> {
                    found.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class));
                });
        return found;
    }

    /** Until the end of the transaction, nobody else can register or change the contest. */
    public void lock(UUID contestId) {
        jdbc.sql("SELECT 1 FROM contests WHERE id = :id FOR UPDATE").param("id", contestId)
                .query(Integer.class).single();
    }

    /** @return when, or nothing if the user is registered already */
    public Optional<Instant> register(UUID contestId, UUID userId) {
        return jdbc.sql("""
                INSERT INTO contest_registrations (contest_id, user_id) VALUES (:contest, :user)
                ON CONFLICT DO NOTHING RETURNING registered_at
                """).param("contest", contestId).param("user", userId)
                .query((rs, n) -> rs.getObject(1, OffsetDateTime.class).toInstant()).optional();
    }

    public boolean cancel(UUID id) {
        return jdbc.sql("UPDATE contests SET status = 'CANCELLED' WHERE id = :id AND status = 'SCHEDULED'")
                .param("id", id).update() == 1;
    }

    public List<UUID> startDue() {
        return jdbc.sql("""
                UPDATE contests SET status = 'RUNNING' WHERE status = 'SCHEDULED' AND starts_at <= now() RETURNING id
                """).query(UUID.class).list();
    }

    public List<UUID> freezeDue() {
        return jdbc.sql("""
                UPDATE contests SET status = 'FROZEN'
                WHERE status = 'RUNNING' AND freeze_at <= now() AND ends_at > now() RETURNING id
                """).query(UUID.class).list();
    }

    public List<UUID> endDue() {
        return jdbc.sql("""
                UPDATE contests SET status = 'ENDED'
                WHERE status IN ('RUNNING','FROZEN') AND ends_at <= now() RETURNING id
                """).query(UUID.class).list();
    }

    /**
     * The contest is over, and the last session too. If one hangs, the others do not wait for longer
     * than 30 minutes. The 10 seconds: a session that started in the last moment must be visible here.
     */
    public List<Contest> closeDue() {
        return jdbc.sql("""
                UPDATE contests c SET closed_at = now()
                WHERE status = 'ENDED' AND closed_at IS NULL AND ends_at < now() - interval '10 seconds'
                  AND (ends_at < now() - interval '30 minutes'
                       OR NOT EXISTS (SELECT 1 FROM sessions s WHERE s.contest_id = c.id
                                      AND s.status IN ('PROVISIONING','ACTIVE','SUBMITTING','EXPIRING')))
                RETURNING *
                """).query(ContestStore::contest).list();
    }

    public boolean finalized(UUID id) {
        return jdbc.sql("UPDATE contests SET status = 'FINALIZED' WHERE id = :id AND status = 'ENDED'")
                .param("id", id).update() == 1;
    }

    public void countSubmission(UUID contestId) {
        jdbc.sql("UPDATE contests SET accepted_submissions = accepted_submissions + 1 WHERE id = :id")
                .param("id", contestId).update();
    }

    private static ContestView view(ResultSet rs, int row) throws SQLException {
        return new ContestView(contest(rs, row), rs.getInt("participants"), rs.getBoolean("registered"));
    }

    private static Contest contest(ResultSet rs, int row) throws SQLException {
        OffsetDateTime freezeAt = rs.getObject("freeze_at", OffsetDateTime.class);
        return new Contest(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("title"),
                rs.getObject("starts_at", OffsetDateTime.class).toInstant(),
                rs.getObject("ends_at", OffsetDateTime.class).toInstant(),
                freezeAt == null ? null : freezeAt.toInstant(),
                ContestStatus.valueOf(rs.getString("status")),
                rs.getObject("max_participants", Integer.class), rs.getInt("accepted_submissions"));
    }

    private static OffsetDateTime utc(Instant time) {
        return time == null ? null : time.atOffset(ZoneOffset.UTC);
    }
}
