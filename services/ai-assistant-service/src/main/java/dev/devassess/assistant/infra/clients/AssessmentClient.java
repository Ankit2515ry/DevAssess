package dev.devassess.assistant.infra.clients;

import java.util.UUID;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange("/internal/v1/sessions")
@ClientRegistrationId("rj-internal")
public interface AssessmentClient {

    record SessionInfo(UUID id, UUID userId, String mode, String status, UUID challengeVersionId, String aiPolicy,
            boolean recorded) {
    }

    @GetExchange("/{id}")
    SessionInfo session(@PathVariable UUID id);
}
