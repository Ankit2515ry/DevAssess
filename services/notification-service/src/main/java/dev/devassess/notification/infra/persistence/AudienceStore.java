package dev.devassess.notification.infra.persistence;

import dev.devassess.platform.events.ContestScheduledV1;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Our copy of who the people are and which contests they take part in. */
@Repository
public class AudienceStore {

    public record Participant(UUID userId, String slug, String title, Instant startsAt) {
    }

    private final JdbcClient jdbc;

    AudienceStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Events of one person are in order, but after a replay an old one can come again. */
    public void saveContact(UUID user, String name, String email, Instant at) {
        jdbc.sql("""
                INSERT INTO user_contacts VALUES (:user, :email, :name, :at)
                ON CONFLICT (user_id) DO UPDATE SET email = excluded.email, display_name = excluded.display_name,
                                                    updated_at = excluded.updated_at
                WHERE user_contacts.updated_at <= excluded.updated_at
                """).param("user", user).param("email", email, java.sql.Types.VARCHAR).param("name", name)
                .param("at", at.atOffset(ZoneOffset.UTC)).update();
    }

    public Optional<String> email(UUID user) {
        return jdbc.sql("SELECT email FROM user_contacts WHERE user_id = :user AND email IS NOT NULL")
                .param("user", user).query(String.class).optional();
    }

    public void saveContest(ContestScheduledV1 contest) {
        jdbc.sql("""
                INSERT INTO contests (id, slug, title, starts_at) VALUES (:id, :slug, :title, :start)
                ON CONFLICT DO NOTHING
                """).param("id", contest.contestId()).param("slug", contest.slug()).param("title", contest.title())
                .param("start", contest.startsAt().atOffset(ZoneOffset.UTC)).update();
    }

    public void saveRegistration(UUID contest, UUID user) {
        jdbc.sql("INSERT INTO contest_registrations (contest_id, user_id) VALUES (:contest, :user) ON CONFLICT DO NOTHING")
                .param("contest", contest).param("user", user).update();
    }

    /** @return the people who wanted to take part */
    public List<Participant> cancel(UUID contest) {
        jdbc.sql("UPDATE contests SET cancelled = true WHERE id = :id").param("id", contest).update();
        return jdbc.sql("""
                SELECT r.user_id, c.slug, c.title, c.starts_at
                FROM contest_registrations r JOIN contests c ON c.id = r.contest_id WHERE c.id = :id
                """).param("id", contest).query(Participant.class).list();
    }

    /** Removes contact details when a user deletes their account (FR-3, design 06 §11). */
    public void deleteUser(UUID userId) {
        jdbc.sql("DELETE FROM user_contacts WHERE user_id = :user").param("user", userId).update();
        jdbc.sql("DELETE FROM notifications WHERE user_id = :user").param("user", userId).update();
        jdbc.sql("DELETE FROM notification_preferences WHERE user_id = :user").param("user", userId).update();
    }

    /** Everybody is reminded once, also people who register in the last minutes. */
    public List<Participant> takeReminders(Duration before, int max) {
        return jdbc.sql("""
                UPDATE contest_registrations r SET reminded_at = now() FROM contests c
                WHERE c.id = r.contest_id AND (r.contest_id, r.user_id) IN (
                    SELECT r2.contest_id, r2.user_id
                    FROM contest_registrations r2 JOIN contests c2 ON c2.id = r2.contest_id
                    WHERE r2.reminded_at IS NULL AND NOT c2.cancelled
                      AND c2.starts_at BETWEEN now() AND now() + :before * interval '1 second'
                    LIMIT :max FOR UPDATE OF r2 SKIP LOCKED)
                RETURNING r.user_id, c.slug, c.title, c.starts_at
                """).param("before", before.toSeconds()).param("max", max).query(Participant.class).list();
    }
}
