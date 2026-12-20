package dev.devassess.notification.infra.redis;

import dev.devassess.notification.infra.persistence.NotificationStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tells open pages that something is new (design 05 §12). Like the streams of submission-service, a
 * message in Valkey says only "this user has news", and each instance reads the state from the
 * database. So a lost message never matters for long.
 */
@Component
public class NotificationStreams implements MessageListener {

    public static final String CHANNEL = "notify:user:";

    private static final Logger log = LoggerFactory.getLogger(NotificationStreams.class);

    private static final class Open {

        private final UUID user;
        private final SseEmitter emitter = new SseEmitter(Duration.ofMinutes(30).toMillis());
        private String lastSent;

        Open(UUID user) {
            this.user = user;
        }
    }

    private final Map<UUID, Set<Open>> open = new ConcurrentHashMap<>();
    private final NotificationStore notifications;
    private final StringRedisTemplate redis;
    private final JsonMapper json;

    NotificationStreams(NotificationStore notifications, StringRedisTemplate redis, JsonMapper json) {
        this.notifications = notifications;
        this.redis = redis;
        this.json = json;
    }

    public SseEmitter open(UUID user) {
        Open stream = new Open(user);
        // First listen, then send the current state: a change in between is sent too, not lost
        open.compute(user, (id, streams) -> {
            Set<Open> all = streams == null ? ConcurrentHashMap.newKeySet() : streams;
            all.add(stream);
            return all;
        });
        stream.emitter.onCompletion(() -> forget(stream));
        stream.emitter.onTimeout(stream.emitter::complete);
        stream.emitter.onError(e -> forget(stream));
        send(stream, false);
        return stream.emitter;
    }

    /** Tells all instances, after the transaction is finished. */
    public void changed(UUID user) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    redis.convertAndSend(CHANNEL + user, "changed");
                } catch (RuntimeException e) {
                    log.warn("Valkey does not answer. Browsers see the change some seconds later: {}", e.toString());
                }
            }
        });
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String channel = new String(message.getChannel(), StandardCharsets.UTF_8);
        open.getOrDefault(UUID.fromString(channel.substring(CHANNEL.length())), Set.of())
                .forEach(stream -> send(stream, false));
    }

    /** Proxies close connections that stay silent. It also finds changes whose message was lost. */
    @Scheduled(fixedRate = 15_000)
    void keepAlive() {
        open.values().forEach(streams -> streams.forEach(stream -> send(stream, true)));
    }

    /** A polite stop waits for open answers, and these never end. Browsers connect again by themselves. */
    @EventListener(ContextClosedEvent.class)
    void closeAll() {
        open.values().forEach(streams -> streams.forEach(stream -> stream.emitter.complete()));
    }

    private void send(Open stream, boolean always) {
        synchronized (stream) {
            try {
                String text = json.writeValueAsString(notifications.unread(stream.user));
                if (!text.equals(stream.lastSent)) {
                    stream.lastSent = text;
                    stream.emitter.send(SseEmitter.event().name("unread").data(text, MediaType.TEXT_PLAIN));
                } else if (always) {
                    stream.emitter.send(SseEmitter.event().comment("keep-alive"));
                }
            } catch (IOException | IllegalStateException e) {
                forget(stream);   // the browser is gone
            } catch (RuntimeException e) {
                log.warn("Could not send the notifications of user {}: {}", stream.user, e.toString());
            }
        }
    }

    private void forget(Open stream) {
        open.computeIfPresent(stream.user, (id, streams) -> {
            streams.remove(stream);
            return streams.isEmpty() ? null : streams;
        });
    }
}
