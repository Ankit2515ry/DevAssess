package dev.devassess.submission.infra.clients;

import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.Manifest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange("/internal/v1/challenge-versions")
@ClientRegistrationId("rj-internal")
public interface ChallengeClient {

    record GradingSpec(String slug, String stackProfile, String imageDigest, String starterKey, String starterSha256,
            List<String> editable, List<String> deny, Manifest.Grading grading, String runnerImageDigest,
            Manifest.App app, int graderRevision, String hiddenTestsKey, String hiddenTestsSha256,
            List<ExpectedTest> expectedTests, List<String> canaries, Map<String, BigDecimal> categories) {
    }

    @GetExchange("/{id}/grading")
    GradingSpec grading(@PathVariable UUID id, @RequestParam String stack);
}
