package dev.devassess.grading.engine;

import dev.devassess.grading.model.TestResult;
import java.util.List;
import java.util.Map;

/**
 * @param buildLog output of the compiler for the candidate's own code; they may see it
 * @param log everything, also from the hidden tests; only for reviewers
 * @param phases name of each step and how long it took, in milliseconds
 */
public record GradingOutcome(Result result, List<TestResult> tests, List<String> ignoredFiles, Integrity integrity,
        Map<String, Long> phases, String buildLog, String log) {

    /** Every result here is fair to the candidate. Problems of the platform are exceptions instead. */
    public enum Result {
        COMPLETED, BUILD_FAILED, BUILD_TIMEOUT, HIDDEN_COMPILE_FAILED, APP_START_TIMEOUT
    }

    /**
     * @param canariesPassed tests that must fail, but passed: somebody changed the results
     * @param missing expected tests that are not in the report
     * @param unexpected tests in the report that nobody expected; they give no points
     */
    public record Integrity(List<String> canariesPassed, List<String> missing, List<String> unexpected) {
    }
}
