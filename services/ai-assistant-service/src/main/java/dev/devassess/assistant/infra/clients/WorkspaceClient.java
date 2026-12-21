package dev.devassess.assistant.infra.clients;

import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/** Only reading. The scope of our token allows nothing else. */
@HttpExchange("/internal/v1/sandboxes/by-session/{sessionId}")
@ClientRegistrationId("rj-internal")
public interface WorkspaceClient {

    record Entry(String path, String type, long size, String change) {
    }

    record Tree(List<Entry> entries, boolean truncated) {
    }

    @GetExchange("/tree")
    Tree tree(@PathVariable UUID sessionId);

    @GetExchange("/file")
    byte[] read(@PathVariable UUID sessionId, @RequestParam String path);
}
