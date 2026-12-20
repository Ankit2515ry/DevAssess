package dev.devassess.submission.infra.clients;

import java.util.UUID;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange("/internal/v1/sessions")
@ClientRegistrationId("rj-internal")
public interface AssessmentClient {

    record PermitRequest(UUID permitId, UUID userId, String kind) {
    }

    record Permit(UUID challengeVersionId, String stackProfile, UUID contestId) {
    }

    @PostExchange("/{id}/submission-permits")
    Permit permit(@PathVariable UUID id, @RequestBody PermitRequest request);

    @PostExchange("/{id}/submission-permits/{permitId}:release")
    void release(@PathVariable UUID id, @PathVariable UUID permitId);
}
