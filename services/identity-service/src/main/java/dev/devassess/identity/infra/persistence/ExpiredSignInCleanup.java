package dev.devassess.identity.infra.persistence;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Spring Authorization Server never deletes its rows, so the table would grow forever. */
@Component
public class ExpiredSignInCleanup {

    private final JdbcClient jdbc;

    ExpiredSignInCleanup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "0 17 * * * *")   // every hour; harmless if two instances do it together
    public int deleteExpired() {
        int removed = jdbc.sql("""
                DELETE FROM oauth2_authorization
                WHERE coalesce(refresh_token_expires_at, access_token_expires_at, authorization_code_expires_at) < now() - interval '1 day'
                """).update();
        jdbc.sql("""
                DELETE FROM oauth2_refresh_token_history h
                WHERE NOT EXISTS (SELECT 1 FROM oauth2_authorization a WHERE a.id = h.authorization_id)
                """).update();
        return removed;
    }
}
