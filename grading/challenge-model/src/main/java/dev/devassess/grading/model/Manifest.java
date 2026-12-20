package dev.devassess.grading.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** The file challenge.config.json of a challenge (design 04 §2.1). Read it with {@link ManifestReader}. */
public record Manifest(int schemaVersion, String slug, String title, String difficulty, List<String> tags,
        int timeLimitMinutes, String aiPolicy, Map<String, Stack> stacks, BlackBox blackBox, Scoring scoring,
        Validation validation) {

    /**
     * @param referenceDir only the files that the correct solution changes
     * @param editable patterns of the files that are taken from the candidate; deny are exceptions
     */
    public record Stack(String starterDir, String referenceDir, List<String> editable, List<String> deny,
            Grading grading) {
    }

    /**
     * @param hiddenTestsDir only for tests inside the candidate's build
     * @param startCommand only for black-box tests: starts the candidate's application
     * @param reports the folder with the JUnit XML files
     */
    public record Grading(GradingMode mode, String hiddenTestsDir, String buildCommand, String testCommand,
            String startCommand, String reports, int timeoutSeconds) {
    }

    /** One set of HTTP tests that grades every stack. */
    public record BlackBox(String suiteDir, String runnerProfile, App app) {
    }

    public record App(int port, String healthPath, int startTimeoutSeconds) {
    }

    /**
     * @param categories points per category
     * @param canaries patterns of tests that must fail. If one passes, somebody changed the results.
     * @param displayNames what candidates see instead of the name of a hidden test
     */
    public record Scoring(Map<String, BigDecimal> categories, List<Rule> rules, List<String> canaries,
            Map<String, String> displayNames) {
    }

    /** @param match a test id with * as a placeholder, for example TodoTest#rejects* */
    public record Rule(String match, String category, BigDecimal weight) {
    }

    public record Validation(int referenceRuns, int maxGradingSeconds, int starterMaxScorePercent) {
    }
}
