package dev.devassess.identity.infra.persistence;

import dev.devassess.identity.domain.ProviderProfile;
import dev.devassess.identity.domain.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Plain SQL through JdbcClient: these few statements are clearer without JPA. */
@Repository
public class UserStore {

    private final JdbcClient jdbc;

    UserStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<User> find(UUID id) {
        return jdbc.sql("""
                SELECT u.id, u.display_name, u.email, u.avatar_url, u.status,
                       array(SELECT role FROM user_roles r WHERE r.user_id = u.id ORDER BY role) AS roles
                FROM users u WHERE u.id = :id
                """)
                .param("id", id)
                .query((row, n) -> new User(row.getObject("id", UUID.class), row.getString("display_name"),
                        row.getString("email"), row.getString("avatar_url"),
                        row.getString("status").equals("ACTIVE"),
                        List.of((String[]) row.getArray("roles").getArray())))
                .optional();
    }

    public Optional<UUID> findByIdentity(String provider, String subject) {
        return jdbc.sql("SELECT user_id FROM user_identities WHERE provider = :provider AND subject = :subject")
                .param("provider", provider).param("subject", subject)
                .query(UUID.class).optional();
    }

    public Optional<UUID> findByEmail(String email) {
        return jdbc.sql("SELECT id FROM users WHERE lower(email) = lower(:email)")
                .param("email", email)
                .query(UUID.class).optional();
    }

    public UUID create(ProviderProfile profile) {
        UUID id = jdbc.sql("""
                INSERT INTO users (display_name, email, avatar_url)
                VALUES (:name, :email, :avatar) RETURNING id
                """)
                .param("name", profile.displayName()).param("email", profile.verifiedEmail())
                .param("avatar", profile.avatarUrl())
                .query(UUID.class).single();
        jdbc.sql("INSERT INTO user_roles (user_id, role) VALUES (:id, 'CANDIDATE')").param("id", id).update();
        return id;
    }

    public void link(UUID userId, String provider, String subject) {
        jdbc.sql("INSERT INTO user_identities (provider, subject, user_id) VALUES (:provider, :subject, :userId)")
                .param("provider", provider).param("subject", subject).param("userId", userId).update();
    }

    public void recordSignIn(UUID userId, ProviderProfile profile) {
        jdbc.sql("""
                UPDATE users SET display_name = :name, avatar_url = :avatar, last_login_at = now() WHERE id = :id
                """)
                .param("name", profile.displayName()).param("avatar", profile.avatarUrl()).param("id", userId)
                .update();
    }

    /** Guarded deletion: anonymizes the profile and removes identities and active tokens (FR-3, 06 §11). */
    public boolean markDeletingAndAnonymize(UUID userId) {
        int updated = jdbc.sql("""
                UPDATE users SET status = 'DELETING', display_name = 'deleted user', email = NULL, avatar_url = NULL
                WHERE id = :id AND status = 'ACTIVE'
                """).param("id", userId).update();
        if (updated != 1) {
            return false;
        }
        jdbc.sql("DELETE FROM user_identities WHERE user_id = :id").param("id", userId).update();
        jdbc.sql("DELETE FROM oauth2_refresh_token_history WHERE principal_name = :name")
                .param("name", userId.toString()).update();
        jdbc.sql("DELETE FROM oauth2_authorization WHERE principal_name = :name")
                .param("name", userId.toString()).update();
        return true;
    }

    public record LinkedProvider(String provider, java.time.Instant linkedAt) {
    }

    public record AccountExport(UUID id, String displayName, String email, String avatarUrl, String status,
            java.time.Instant createdAt, java.time.Instant lastLoginAt, List<String> roles,
            List<LinkedProvider> providers) {
    }

    public Optional<AccountExport> exportAccount(UUID userId) {
        List<LinkedProvider> providers = jdbc.sql("""
                SELECT provider, linked_at FROM user_identities WHERE user_id = :id ORDER BY provider
                """).param("id", userId)
                .query((row, n) -> new LinkedProvider(row.getString("provider"),
                        row.getTimestamp("linked_at").toInstant()))
                .list();
        return jdbc.sql("""
                SELECT u.id, u.display_name, u.email, u.avatar_url, u.status, u.created_at, u.last_login_at,
                       array(SELECT role FROM user_roles r WHERE r.user_id = u.id ORDER BY role) AS roles
                FROM users u WHERE u.id = :id AND u.status = 'ACTIVE'
                """).param("id", userId)
                .query((row, n) -> new AccountExport(
                        row.getObject("id", UUID.class),
                        row.getString("display_name"),
                        row.getString("email"),
                        row.getString("avatar_url"),
                        row.getString("status"),
                        row.getTimestamp("created_at").toInstant(),
                        row.getTimestamp("last_login_at") == null ? null : row.getTimestamp("last_login_at").toInstant(),
                        List.of((String[]) row.getArray("roles").getArray()),
                        providers))
                .optional();
    }
}
