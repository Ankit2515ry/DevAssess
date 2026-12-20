package dev.devassess.submission.infra.redis;

import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.infra.persistence.SubmissionStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Progress for browsers with Server-Sent Events (design 05 §12). A message in Valkey says only "this
 * submission changed". Each instance then reads the state from the database and sends it. So a lost
 * message or a new connection never shows something old.
 */
@Component
public class SubmissionStreams implements MessageListener {

    public static final String CHANNEL = "sub:events:";

    private static final Logger log = LoggerFactory.getLogger(SubmissionStreams.class);

    private static final class Open {

        private final UUID submission;
        private final SseEmitter emitter = new SseEmitter(Duration.ofMinutes(30).toMillis());
        private String lastSent;

        Open(UUID submission) {
            this.submission = submission;
        }
    }

    private final Map<UUID, Set<Open>> open = new ConcurrentHashMap<>();
    private final SubmissionStore submissions;
    private final StringRedisTemplate redis;
    private final JsonMapper json;

    SubmissionStreams(SubmissionStore submissions, StringRedisTemplate redis, JsonMapper json) {
        this.submissions = submissions;
        this.redis = redis;
        this.json = json;
    }

    public SseEmitter open(UUID submission) {
        Open stream = new Open(submission);
        // First listen, then send the current state: a change in between is sent too, not lost
        open.compute(submission, (id, streams) -> {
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
    public void changed(UUID submission) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    redis.convertAndSend(CHANNEL + submission, "changed");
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

    private void send(Open stream, boolean always) {
        // One at a time: otherwise an older state could overtake a newer one
        synchronized (stream) {
            try {
                Submission s = submissions.find(stream.submission).orElseThrow();
                boolean graded = s.score() != null;
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("status", s.status());
                if (graded) {
                    data.put("score", s.score());
                    data.put("maxScore", s.maxScore());
                    data.put("categories", json.readValue(s.categoryScores(), JsonNode.class));
                } else {
                    data.put("phase", s.phase());
                }
                String text = json.writeValueAsString(data);
                if (!text.equals(stream.lastSent)) {
                    stream.lastSent = text;
                    stream.emitter.send(SseEmitter.event().name(graded ? "graded" : "status")
                            .data(text, MediaType.TEXT_PLAIN));
                } else if (always) {
                    stream.emitter.send(SseEmitter.event().comment("keep-alive"));
                }
                if (s.status().finished()) {
                    stream.emitter.complete();
                    forget(stream);
                }
            } catch (IOException | IllegalStateException e) {
                forget(stream);   // the browser is gone
            } catch (RuntimeException e) {
                log.warn("Could not send the state of submission {}: {}", stream.submission, e.toString());
            }
        }
    }

    private void forget(Open stream) {
        open.computeIfPresent(stream.submission, (id, streams) -> {
            streams.remove(stream);
            return streams.isEmpty() ? null : streams;
        });
    }
}
