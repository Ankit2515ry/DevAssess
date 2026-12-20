package dev.devassess.preview;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

/** Finds the sandbox for an address such as 3f…9a.preview.localhost. workspace-service writes the entries. */
@Component
class Previews {

    private final ReactiveStringRedisTemplate redis;
    private final Pattern host;

    Previews(ReactiveStringRedisTemplate redis, PreviewProperties properties) {
        this.redis = redis;
        this.host = Pattern.compile("([0-9a-f]{32})\\." + Pattern.quote(properties.domain()) + "(:[0-9]{1,5})?");
    }

    /** @return the address at the node agent; empty if the token is unknown or its sandbox is gone */
    Mono<URI> find(String hostHeader) {
        Matcher matcher = hostHeader == null ? null : host.matcher(hostHeader);
        if (matcher == null || !matcher.matches()) {
            return Mono.empty();
        }
        var hashes = redis.<String, String>opsForHash();
        return hashes.entries("preview:" + matcher.group(1)).collectMap(e -> e.getKey(), e -> e.getValue())
                .filter(preview -> preview.containsKey("sandboxId") && preview.containsKey("port"))
                .flatMap(preview -> hashes.get("route:sbx:" + preview.get("sandboxId"), "agentUrl")
                        .map(agent -> UriComponentsBuilder.fromUriString(agent).pathSegment("v1", "sandboxes",
                                preview.get("sandboxId"), "ports", preview.get("port")).build().toUri()));
    }
}
