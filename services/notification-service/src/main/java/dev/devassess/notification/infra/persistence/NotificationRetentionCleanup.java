package dev.devassess.notification.infra.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Removes old read notifications according to the retention policy (design 06 §11). */
@Component
class NotificationRetentionCleanup {

    private static final Logger log = LoggerFactory.getLogger(NotificationRetentionCleanup.class);

    private final JdbcClient jdbc;
    private final int readRetentionDays;

    NotificationRetentionCleanup(JdbcClient jdbc,
            @Value("${devassess.retention.read-notifications-days:90}") int readRetentionDays) {
        this.jdbc = jdbc;
        this.readRetentionDays = readRetentionDays;
    }

    @Scheduled(cron = "0 47 3 * * *")
    int deleteOldRead() {
        int removed = jdbc.sql("""
                DELETE FROM notifications
                WHERE read_at IS NOT NULL AND read_at < now() - (:days * interval '1 day')
                """).param("days", readRetentionDays).update();
        if (removed > 0) {
            log.info("Removed {} read notifications older than {} days", removed, readRetentionDays);
        }
        return removed;
    }
}
