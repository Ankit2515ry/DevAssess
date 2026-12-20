package dev.devassess.workspace.infra.redis;

import dev.devassess.workspace.domain.Sandbox;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * One-time tickets for the WebSocket, and addresses of previews (design 05 §4 and §10). We write them into Valkey, and
 * stream-gateway reads and deletes them in one step, so a ticket works only once.
 */
@Component
public class StreamTickets {

    public static final Duration LIFETIME = Duration.ofSeconds(30);
    private static final Duration PREVIEW_LIFETIME = Duration.ofHours(12);

    private final SecureRandom random = new SecureRandom();
    private final StringRedisTemplate redis;
    private final JsonMapper json;

    StreamTickets(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public String create(Sandbox sandbox, String agentUrl) {
        writeRoute(sandbox, agentUrl);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set("ws:ticket:" + ticket, json.writeValueAsString(Map.of("userId", sandbox.userId(),
                "sessionId", sandbox.sessionId(), "sandboxId", sandbox.id(), "recorded", sandbox.recorded())), LIFETIME);
        return ticket;
    }

    /**
     * Makes one port of a sandbox visible under an address that nobody can guess (design 03 §11).
     * The token is the permission, like a key. It stops working when the sandbox is gone, because
     * then there is no route any more.
     */
    public String createPreview(Sandbox sandbox, String agentUrl, int port) {
        writeRoute(sandbox, agentUrl);
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);   // host names know no capital letters
        String key = "preview:" + token;
        redis.opsForHash().putAll(key, Map.of("sandboxId", sandbox.id().toString(), "port", String.valueOf(port),
                "userId", sandbox.userId().toString()));
        redis.expire(key, PREVIEW_LIFETIME);
        return token;
    }

    /** Written again with every ticket, because Valkey may have lost it meanwhile. */
    private void writeRoute(Sandbox sandbox, String agentUrl) {
        String route = route(sandbox.id());
        redis.opsForHash().putAll(route, Map.of("node", sandbox.nodeId(), "agentUrl", agentUrl,
                "containerId", String.valueOf(sandbox.containerId())));
        redis.expire(route, Duration.ofHours(24));
    }

    public void forget(UUID sandboxId) {
        redis.delete(route(sandboxId));
    }

    private static String route(UUID sandboxId) {
        return "route:sbx:" + sandboxId;
    }
}
