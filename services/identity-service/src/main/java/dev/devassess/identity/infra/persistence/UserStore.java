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
}
