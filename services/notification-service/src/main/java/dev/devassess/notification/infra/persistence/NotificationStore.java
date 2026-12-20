package dev.devassess.notification.infra.persistence;

import dev.devassess.notification.domain.Notification;
import dev.devassess.notification.domain.Preferences;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class NotificationStore {

    /** What a browser needs to know: is there something new? */
    public record Unread(int unread, UUID latest) {
    }

    private final JdbcClient jdbc;
    private final JsonMapper json;

    NotificationStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void insert(UUID id, UUID user, String type, Map<String, String> data, boolean byEmail) {
        jdbc.sql("""
                INSERT INTO notifications (id, user_id, type, payload, email_state)
                VALUES (:id, :user, :type, cast(:payload AS jsonb), :email)
                """).param("id", id).param("user", user).param("type", type)
                .param("payload", json.writeValueAsString(data)).param("email", byEmail ? "DUE" : "NONE").update();
    }

    /** Newest first. */
    public List<Notification> list(UUID user, UUID before, int max) {
        return jdbc.sql("""
                SELECT * FROM notifications
                WHERE user_id = :user AND (cast(:before AS uuid) IS NULL OR id < :before)
                ORDER BY id DESC LIMIT :max
                """).param("user", user).param("before", before, Types.OTHER).param("max", max)
                .query(this::row).list();
    }

    public Unread unread(UUID user) {
        return jdbc.sql("""
                SELECT (SELECT count(*) FROM notifications WHERE user_id = :user AND read_at IS NULL) AS unread,
                       (SELECT id FROM notifications WHERE user_id = :user ORDER BY id DESC LIMIT 1) AS latest
                """).param("user", user).query(Unread.class).single();
    }

    /** @return false if this user has no such notification; reading it twice is fine */
    public boolean markRead(UUID id, UUID user) {
        return jdbc.sql("UPDATE notifications SET read_at = coalesce(read_at, now()) WHERE id = :id AND user_id = :user")
                .param("id", id).param("user", user).update() == 1;
    }

    public void markAllRead(UUID user) {
        jdbc.sql("UPDATE notifications SET read_at = now() WHERE user_id = :user AND read_at IS NULL")
                .param("user", user).update();
    }

    public Preferences preferences(UUID user) {
        return jdbc.sql("SELECT email_enabled, types_disabled FROM notification_preferences WHERE user_id = :user")
                .param("user", user)
                .query((rs, n) -> new Preferences(rs.getBoolean(1), List.of((String[]) rs.getArray(2).getArray())))
                .optional().orElse(new Preferences(true, List.of()));
    }

    public void save(UUID user, Preferences preferences) {
        jdbc.sql("""
                INSERT INTO notification_preferences VALUES (:user, :enabled, :disabled)
                ON CONFLICT (user_id) DO UPDATE SET email_enabled = excluded.email_enabled,
                                                    types_disabled = excluded.types_disabled
                """).param("user", user).param("enabled", preferences.emailEnabled())
                .param("disabled", preferences.disabledTypes().toArray(String[]::new)).update();
    }

    // ---- emails

    /** @param email null if we know no address, or if this person does not want this email */
    public record Email(Notification notification, int attempt, String email, String name) {
    }

    /**
     * Takes emails that have to be sent. SKIP LOCKED: several instances get different ones. The next
     * time is set now already, so if this instance crashes, another one sends the email later.
     */
    public List<Email> takeDue(int max, Duration again) {
        return jdbc.sql("""
                WITH taken AS (
                    UPDATE notifications SET email_attempts = email_attempts + 1,
                           email_next_at = now() + :again * interval '1 second'
                    WHERE id IN (SELECT id FROM notifications WHERE email_state = 'DUE' AND email_next_at <= now()
                                 ORDER BY email_next_at LIMIT :max FOR UPDATE SKIP LOCKED)
                    RETURNING *)
                SELECT t.*, c.display_name,
                       CASE WHEN coalesce(p.email_enabled, true) AND NOT t.type = ANY(coalesce(p.types_disabled, '{}'))
                            THEN c.email END AS email
                FROM taken t LEFT JOIN user_contacts c USING (user_id) LEFT JOIN notification_preferences p USING (user_id)
                """).param("again", again.toSeconds()).param("max", max)
                .query((rs, n) -> new Email(row(rs, n), rs.getInt("email_attempts"), rs.getString("email"),
                        rs.getString("display_name"))).list();
    }

    public void emailFinished(UUID id, String state) {
        jdbc.sql("UPDATE notifications SET email_state = :state WHERE id = :id").param("id", id)
                .param("state", state).update();
    }

    public void emailAgainIn(UUID id, Duration pause) {
        jdbc.sql("UPDATE notifications SET email_next_at = now() + :pause * interval '1 second' WHERE id = :id")
                .param("id", id).param("pause", pause.toSeconds()).update();
    }

    private Notification row(ResultSet rs, int n) throws SQLException {
        return new Notification(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("type"), json.readValue(rs.getString("payload"), new TypeReference<>() { }),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(), rs.getObject("read_at") != null);
    }
}
