package dev.devassess.assessment.infra.clients;

import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/** Spring writes the code for this interface. The annotation adds a token of this service. */
@HttpExchange("/internal/v1")
@ClientRegistrationId("rj-internal")
public interface ChallengeClient {

    record LaunchSpec(UUID challengeVersionId, int timeLimitMinutes, String aiPolicy, String stackProfile,
            String imageDigest, int reservationMb, int limitMb, String starterKey, String starterSha256,
            String visibleTestCommand) {
    }

    record CurrentVersion(UUID challengeVersionId, String slug, String title, int timeLimitMinutes,
            List<String> stacks) {
    }

    @GetExchange("/challenges/{slug}/stacks/{stackProfile}")
    LaunchSpec launchSpec(@PathVariable String slug, @PathVariable String stackProfile);

    @GetExchange("/challenge-versions/{id}/stacks/{stackProfile}")
    LaunchSpec launchSpec(@PathVariable UUID id, @PathVariable String stackProfile);

    @GetExchange("/challenges/{slug}")
    CurrentVersion currentVersion(@PathVariable String slug);
}
