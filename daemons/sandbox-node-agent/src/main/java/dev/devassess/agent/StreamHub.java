package dev.devassess.agent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** Knows the open streams of each sandbox. */
@Component
class StreamHub {

    private final ConcurrentHashMap<UUID, Set<Stream>> streams = new ConcurrentHashMap<>();

    void add(Stream stream) {
        streams.compute(stream.sandbox(), (id, open) -> {
            Set<Stream> all = open == null ? ConcurrentHashMap.newKeySet() : open;
            all.add(stream);
            return all;
        });
    }

    void remove(Stream stream) {
        streams.computeIfPresent(stream.sandbox(), (id, open) -> {
            open.remove(stream);
            return open.isEmpty() ? null : open;
        });
    }

    boolean hasStreams(UUID sandbox) {
        return streams.containsKey(sandbox);
    }

    void send(UUID sandbox, Map<String, ?> message) {
        streams.getOrDefault(sandbox, Set.of()).forEach(stream -> stream.send(message));
    }

    void sandboxGone(UUID sandbox) {
        send(sandbox, Map.of("type", "sandbox.state", "state", "DESTROYED"));
        streams.getOrDefault(sandbox, Set.of()).forEach(stream -> stream.close(Stream.SANDBOX_GONE));
    }
}
