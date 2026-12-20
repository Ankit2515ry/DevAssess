package dev.devassess.stream;

import java.net.URI;
import java.util.UUID;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/** Exchanges a ticket from workspace-service for the address of the sandbox. */
@Component
class Tickets {

    /** @param recorded commands and test results are recorded; null means no */
    record Ticket(UUID userId, UUID sessionId, UUID sandboxId, Boolean recorded) {
    }

    record Target(Ticket ticket, URI agent) {
    }

    private final ReactiveStringRedisTemplate redis;
    private final JsonMapper json;

    Tickets(ReactiveStringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    /** @return empty if the ticket is unknown, too old or already used */
    Mono<Target> redeem(String ticket) {
        if (!ticket.matches("[A-Za-z0-9_-]{20,100}")) {
            return Mono.empty();
        }
        return redis.opsForValue().getAndDelete("ws:ticket:" + ticket)   // one step, so it works only once
                .map(text -> json.readValue(text, Ticket.class))
                .flatMap(found -> redis.<String, String>opsForHash()
                        .get("route:sbx:" + found.sandboxId(), "agentUrl")
                        .map(agentUrl -> new Target(found, address(agentUrl, found.sandboxId()))));
    }

    private static URI address(String agentUrl, UUID sandbox) {
        URI agent = URI.create(agentUrl);
        return UriComponentsBuilder.fromUri(agent).scheme(agent.getScheme().equals("https") ? "wss" : "ws")
                .pathSegment("v1", "sandboxes", sandbox.toString(), "stream").build().toUri();
    }
}
