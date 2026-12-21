package dev.devassess.assistant.infra.clients;

import java.util.UUID;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange("/internal/v1/challenge-versions")
@ClientRegistrationId("rj-internal")
public interface ChallengeClient {

    /** The text that the candidate sees. Nothing about the hidden tests. */
    record Ticket(String text) {
    }

    @GetExchange("/{id}/ticket")
    Ticket ticket(@PathVariable UUID id);
}
