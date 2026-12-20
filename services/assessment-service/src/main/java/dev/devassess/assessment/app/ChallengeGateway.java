package dev.devassess.assessment.app;

import dev.devassess.assessment.infra.clients.ChallengeClient;
import dev.devassess.assessment.infra.clients.ChallengeClient.CurrentVersion;
import dev.devassess.assessment.infra.clients.ChallengeClient.LaunchSpec;
import dev.devassess.platform.web.ApiException;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/** Asks challenge-service and turns its errors into clear answers for the user. */
@Component
class ChallengeGateway {

    private static final Logger log = LoggerFactory.getLogger(ChallengeGateway.class);

    private final ChallengeClient challenges;

    ChallengeGateway(ChallengeClient challenges) {
        this.challenges = challenges;
    }

    LaunchSpec launchSpec(String slug, String stackProfile) {
        return ask(() -> challenges.launchSpec(slug, stackProfile),
                "There is no published challenge with this slug and stack.");
    }

    LaunchSpec launchSpec(UUID versionId, String stackProfile) {
        return ask(() -> challenges.launchSpec(versionId, stackProfile),
                "The challenge of this contest has no such stack.");
    }

    CurrentVersion currentVersion(String slug) {
        return ask(() -> challenges.currentVersion(slug), "There is no published challenge \"" + slug + "\".");
    }

    private static <T> T ask(Supplier<T> question, String notFound) {
        try {
            return question.get();
        } catch (HttpClientErrorException.NotFound e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND", "Challenge not found", notFound);
        } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
            log.warn("challenge-service did not answer: {}", e.toString());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Service Unavailable",
                    "The service is not available right now. Please try again soon.");
        }
    }
}
