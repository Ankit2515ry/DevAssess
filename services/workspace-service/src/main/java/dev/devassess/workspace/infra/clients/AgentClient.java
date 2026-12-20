package dev.devassess.workspace.infra.clients;

import dev.devassess.platform.web.ApiException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Calls the node agent of a host (design 03 §16). Errors of the agent keep their code. If the agent
 * does not answer, the caller gets 503.
 */
@Component
public class AgentClient {

    /** @param change NEW or MODIFIED compared with the starter, or null */
    public record Entry(String path, String type, long size, String sha256, String change) {
    }

    public record Tree(List<Entry> entries, boolean truncated) {
    }

    /** @param key in the workspaces bucket */
    public record Snapshot(String key, String sha256, long bytes) {
    }

    private record Created(String containerId) {
    }

    private final RestClient http;

    AgentClient(RestClient.Builder builder, @Value("${devassess.agent-secret}") String secret) {
        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        requests.setReadTimeout(Duration.ofSeconds(60));
        this.http = builder.requestFactory(requests)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + secret).build();
    }

    public String create(String agentUrl, UUID sandbox, String image, int memoryMb) {
        return call(() -> http.post().uri(uri(agentUrl))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("sandboxId", sandbox, "image", image, "memoryMb", memoryMb))
                .retrieve().body(Created.class)).containerId();
    }

    /** @param manifestKey the autosave to continue with, or null */
    public record Hydrate(String starterKey, String sha256, UUID sessionId, String manifestKey, Instant savedAt) {
    }

    /** @param manifestKey null if the candidate has not changed anything */
    public record Saved(String manifestKey, Instant savedAt) {
    }

    /** @param change NEW, MODIFIED or DELETED */
    public record Difference(String path, String change) {
    }

    public void hydrate(String agentUrl, UUID sandbox, Hydrate files) {
        call(() -> http.post().uri(uri(agentUrl, sandbox.toString(), "hydrate"))
                .contentType(MediaType.APPLICATION_JSON)
                .body(files)
                .retrieve().toBodilessEntity());
    }

    public void destroy(String agentUrl, UUID sandbox) {
        call(() -> http.delete().uri(uri(agentUrl, sandbox.toString())).retrieve().toBodilessEntity());
    }

    /** Stops all programs of the sandbox and stores its files. Remove the sandbox afterwards. */
    public Saved autosave(String agentUrl, UUID sandbox, UUID sessionId) {
        return call(() -> http.post().uri(uri(agentUrl, sandbox.toString(), "autosaves"))
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("sessionId", sessionId))
                .retrieve().body(Saved.class));
    }

    public List<Difference> changes(String agentUrl, UUID sandbox) {
        return call(() -> http.get().uri(uri(agentUrl, sandbox.toString(), "changes")).retrieve()
                .body(new ParameterizedTypeReference<List<Difference>>() { }));
    }

    /** A file as it was in the beginning. */
    public byte[] starterFile(String agentUrl, UUID sandbox, String path) {
        return call(() -> http.get().uri(file(agentUrl, sandbox, "starter", path)).retrieve().body(byte[].class));
    }

    public Tree tree(String agentUrl, UUID sandbox) {
        return call(() -> http.get().uri(uri(agentUrl, sandbox.toString(), "tree")).retrieve().body(Tree.class));
    }

    public ResponseEntity<byte[]> read(String agentUrl, UUID sandbox, String path) {
        return call(() -> http.get().uri(file(agentUrl, sandbox, path)).retrieve().toEntity(byte[].class));
    }

    public ResponseEntity<Void> write(String agentUrl, UUID sandbox, String path, byte[] bytes, String ifMatch) {
        return call(() -> http.put().uri(file(agentUrl, sandbox, path))
                .headers(h -> ifMatch(h, ifMatch))
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(bytes)
                .retrieve().toBodilessEntity());
    }

    public void delete(String agentUrl, UUID sandbox, String path, String ifMatch) {
        call(() -> http.method(HttpMethod.DELETE).uri(file(agentUrl, sandbox, path))
                .headers(h -> ifMatch(h, ifMatch)).retrieve().toBodilessEntity());
    }

    public void move(String agentUrl, UUID sandbox, String from, String to) {
        call(() -> http.post().uri(uri(agentUrl, sandbox.toString(), "files:move"))
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("from", from, "to", to))
                .retrieve().toBodilessEntity());
    }

    public void runTests(String agentUrl, UUID sandbox, UUID runId, String command) {
        call(() -> http.post().uri(uri(agentUrl, sandbox.toString(), "visible-tests:run"))
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("runId", runId, "command", command))
                .retrieve().toBodilessEntity());
    }

    public Snapshot snapshot(String agentUrl, UUID sandbox, UUID requestId, boolean freeze, boolean strict) {
        return call(() -> http.post().uri(uri(agentUrl, sandbox.toString(), "snapshots"))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("requestId", requestId, "freeze", freeze, "strict", strict))
                .retrieve().body(Snapshot.class));
    }

    private static void ifMatch(HttpHeaders headers, String value) {
        if (value != null) {
            headers.set(HttpHeaders.IF_MATCH, value);
        }
    }

    private static URI file(String agentUrl, UUID sandbox, String path) {
        return file(agentUrl, sandbox, "files", path);
    }

    private static URI file(String agentUrl, UUID sandbox, String kind, String path) {
        return UriComponentsBuilder.fromUriString(agentUrl).pathSegment("v1", "sandboxes", sandbox.toString(), kind)
                .pathSegment(path.split("/")).encode().build().toUri();
    }

    private static URI uri(String agentUrl, String... parts) {
        return UriComponentsBuilder.fromUriString(agentUrl).pathSegment("v1", "sandboxes").pathSegment(parts)
                .encode().build().toUri();
    }

    private static <T> T call(java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            ProblemDetail problem = e.getStatusCode().is4xxClientError() && e.getStatusCode().value() != 401
                    ? e.getResponseBodyAs(ProblemDetail.class) : null;
            if (problem == null || problem.getProperties() == null || problem.getProperties().get("code") == null) {
                throw unavailable(e);   // a problem between us and the agent, not a mistake of the user
            }
            ApiException known = new ApiException(HttpStatus.valueOf(e.getStatusCode().value()),
                    problem.getProperties().get("code").toString(), problem.getTitle(), problem.getDetail());
            known.initCause(e);
            throw known;
        } catch (ResourceAccessException e) {
            throw unavailable(e);
        }
    }

    private static ApiException unavailable(Exception cause) {
        ApiException error = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SANDBOX_HOST_UNAVAILABLE",
                "Sandbox host unavailable", "The computer that runs this workspace does not answer. "
                        + "Please try again soon.");
        error.initCause(cause);
        return error;
    }
}
