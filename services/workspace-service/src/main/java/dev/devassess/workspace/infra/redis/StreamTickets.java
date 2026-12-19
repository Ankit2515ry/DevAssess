package dev.devassess.workspace.infra.redis;

import dev.devassess.workspace.domain.Sandbox;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * One-time tickets for the WebSocket (design 05 §4 and §10). We write them into Valkey, and
 * stream-gateway reads and deletes them in one step, so a ticket works only once.
 */
@Component
public class StreamTickets {

    public static final Duration LIFETIME = Duration.ofSeconds(30);

    private final SecureRandom random = new SecureRandom();
    private final StringRedisTemplate redis;
    private final JsonMapper json;

    StreamTickets(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public String create(Sandbox sandbox, String agentUrl) {
        // Written again with every ticket, because Valkey may have lost it meanwhile
        String route = route(sandbox.id());
        redis.opsForHash().putAll(route, Map.of("node", sandbox.nodeId(), "agentUrl", agentUrl,
                "containerId", String.valueOf(sandbox.containerId())));
        redis.expire(route, Duration.ofHours(24));

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set("ws:ticket:" + ticket, json.writeValueAsString(Map.of("userId", sandbox.userId(),
                "sessionId", sandbox.sessionId(), "sandboxId", sandbox.id())), LIFETIME);
        return ticket;
    }

    public void forget(UUID sandboxId) {
        redis.delete(route(sandboxId));
    }

    private static String route(UUID sandboxId) {
        return "route:sbx:" + sandboxId;
    }
}
