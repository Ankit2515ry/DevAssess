package dev.devassess.submission.infra.clients;

import java.util.UUID;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange("/internal/v1/sandboxes")
@ClientRegistrationId("rj-internal")
public interface WorkspaceClient {

    /** The same requestId always gives the same archive. */
    record SnapshotRequest(UUID requestId, boolean freeze, boolean strict) {
    }

    record Snapshot(String key, String sha256, long bytes) {
    }

    @PostExchange("/by-session/{sessionId}/snapshots")
    Snapshot snapshot(@PathVariable UUID sessionId, @RequestBody SnapshotRequest request);
}
