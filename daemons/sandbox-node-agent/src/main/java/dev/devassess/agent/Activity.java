package dev.devassess.agent;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** When somebody used a sandbox for the last time (design 03 §13). Only in memory: after a restart, everything counts as just used. */
@Component
class Activity {

    private final Instant started = Instant.now();
    private final ConcurrentHashMap<UUID, Instant> last = new ConcurrentHashMap<>();
    private final StreamHub hub;

    Activity(StreamHub hub) {
        this.hub = hub;
    }

    void touch(UUID sandbox) {
        last.put(sandbox, Instant.now());
    }

    void forget(UUID sandbox) {
        last.remove(sandbox);
    }

    /** An open editor page counts as activity, even if nobody types. */
    long idleSeconds(UUID sandbox) {
        if (hub.hasStreams(sandbox)) {
            touch(sandbox);
        }
        return Math.max(0, Duration.between(last.getOrDefault(sandbox, started), Instant.now()).toSeconds());
    }
}
