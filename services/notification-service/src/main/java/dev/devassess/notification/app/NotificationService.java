package dev.devassess.notification.app;

import dev.devassess.notification.domain.Notification;
import dev.devassess.notification.domain.Preferences;
import dev.devassess.notification.infra.persistence.AudienceStore;
import dev.devassess.notification.infra.persistence.AudienceStore.Participant;
import dev.devassess.notification.infra.persistence.NotificationStore;
import dev.devassess.notification.infra.persistence.NotificationStore.Unread;
import dev.devassess.notification.infra.redis.NotificationStreams;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private static final Duration REMIND_BEFORE = Duration.ofMinutes(15);
    /** After a long stop, people see old news on the page, but they get no emails about them. */
    private static final Duration EMAIL_MAX_AGE = Duration.ofHours(1);

    private final NotificationStore notifications;
    private final AudienceStore audience;
    private final NotificationStreams streams;

    NotificationService(NotificationStore notifications, AudienceStore audience, NotificationStreams streams) {
        this.notifications = notifications;
        this.audience = audience;
        this.streams = streams;
    }

    /** @param happenedAt the time of the event */
    @Transactional
    public void notify(UUID user, String type, Map<String, String> data, Instant happenedAt) {
        boolean fresh = happenedAt.isAfter(Instant.now().minus(EMAIL_MAX_AGE));
        notifications.insert(UuidV7.create(), user, type, data, fresh);
        streams.changed(user);
    }

    /** Runs in every instance: each registration goes to one of them, and only once. */
    @Scheduled(fixedDelay = 5_000)
    @Transactional
    public void remind() {
        for (Participant p : audience.takeReminders(REMIND_BEFORE, 500)) {
            notify(p.userId(), Notification.CONTEST_STARTING, contestData(p), Instant.now());
        }
    }

    @Transactional
    public void contestCancelled(UUID contest, Instant happenedAt) {
        for (Participant p : audience.cancel(contest)) {
            notify(p.userId(), Notification.CONTEST_CANCELLED, contestData(p), happenedAt);
        }
    }

    private static Map<String, String> contestData(Participant p) {
        return Map.of("contestSlug", p.slug(), "contestTitle", p.title(), "startsAt", p.startsAt().toString());
    }

    public List<Notification> list(UUID user, UUID before, int max) {
        return notifications.list(user, before, max);
    }

    public Unread unread(UUID user) {
        return notifications.unread(user);
    }

    @Transactional
    public void read(UUID id, UUID user) {
        if (!notifications.markRead(id, user)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "Notification not found",
                    "You have no notification with this id.");
        }
        streams.changed(user);
    }

    @Transactional
    public void readAll(UUID user) {
        notifications.markAllRead(user);
        streams.changed(user);
    }

    public Preferences preferences(UUID user) {
        return notifications.preferences(user);
    }

    public void save(UUID user, Preferences preferences) {
        notifications.save(user, preferences);
    }

    /** @return null if the provider has not verified any */
    public String emailOf(UUID user) {
        return audience.email(user).orElse(null);
    }
}
