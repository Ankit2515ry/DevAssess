package dev.devassess.challenge.domain;

import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.GradingMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * A challenge that passed the validation of challenge-cli. Its files are already in S3.
 *
 * @param contentHash covers everything except the hidden tests and their rules
 */
public record NewVersion(@NotNull @Pattern(regexp = "[0-9a-f]{64}") String contentHash,
        @NotNull @Pattern(regexp = "[0-9a-f]{40}") String sourceCommit, @NotNull JsonNode manifest,
        @NotBlank String ticketKey, @NotEmpty List<@Valid Stack> stacks, @NotNull @Valid Grader grader) {

    public record Stack(@NotBlank String stackProfile, @NotBlank String starterKey,
            @NotNull @Pattern(regexp = "[0-9a-f]{64}") String starterSha256, @NotNull GradingMode gradingMode,
            @NotEmpty List<String> editable, @NotNull List<String> deny) {
    }

    /** @param expectedTests per stack profile */
    public record Grader(@NotBlank String hiddenTestsKey,
            @NotNull @Pattern(regexp = "[0-9a-f]{64}") String hiddenTestsSha256,
            @NotEmpty Map<String, @NotEmpty List<ExpectedTest>> expectedTests, @NotBlank String validationReportKey,
            @NotBlank String reason) {
    }
}
