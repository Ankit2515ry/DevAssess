package dev.devassess.challenge.domain;

import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.Manifest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything that is needed to grade a submission, with the newest grader revision.
 *
 * @param runnerImageDigest the image for black-box tests, or null
 * @param app how to reach the application, only for black-box tests
 * @param categories points per category
 */
public record GradingSpec(UUID challengeVersionId, String slug, String stackProfile, String imageDigest,
        String starterKey, String starterSha256, List<String> editable, List<String> deny, Manifest.Grading grading,
        String runnerImageDigest, Manifest.App app, int graderRevision, String hiddenTestsKey,
        String hiddenTestsSha256, List<ExpectedTest> expectedTests, List<String> canaries,
        Map<String, BigDecimal> categories) {
}
