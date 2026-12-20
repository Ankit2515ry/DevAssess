package dev.devassess.stream;

import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Only one browser tab controls a session (FR-14). The newest connection writes its id into
 * Valkey. The older one, perhaps on another instance of this service, looks there every two
 * seconds and sees that it is not the owner any more.
 */
@Component
class Owners {

    private static final Logger log = LoggerFactory.getLogger(Owners.class);
    private static final Duration LOOK_EVERY = Duration.ofSeconds(2);
    private static final Duration LIFETIME = Duration.ofSeconds(30);

    private final ReactiveStringRedisTemplate redis;

    Owners(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    Mono<Boolean> claim(UUID session, String connection) {
        return redis.opsForValue().set(key(session), connection, LIFETIME);
    }

    /** Ends when another connection has taken the session. If Valkey does not answer, nothing happens. */
    Mono<Void> lost(UUID session, String connection) {
        return Flux.interval(LOOK_EVERY).onBackpressureDrop()
                .concatMap(tick -> redis.opsForValue().get(key(session)).defaultIfEmpty("")
                        .flatMap(owner -> owner.isEmpty() || owner.equals(connection)
                                ? claim(session, connection).thenReturn(false) : Mono.just(true))
                        .onErrorResume(e -> {
                            log.debug("Could not look up the owner of {}: {}", session, e.toString());
                            return Mono.just(false);
                        }))
                .filter(taken -> taken).next().then();
    }

    private static String key(UUID session) {
        return "stream:owner:" + session;
    }
}
