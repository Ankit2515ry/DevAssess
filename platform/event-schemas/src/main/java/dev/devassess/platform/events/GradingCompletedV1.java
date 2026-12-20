package dev.devassess.platform.events;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The result of one job. The grader reports only facts; submission-service computes the score.
 *
 * @param outcome COMPLETED, BUILD_FAILED, BUILD_TIMEOUT, HIDDEN_COMPILE_FAILED or APP_START_TIMEOUT
 * @param phases how long each step took, in milliseconds
 * @param buildLog output of the compiler for the candidate's own code; null if the build worked
 * @param logKey everything, in the artifacts bucket, only for reviewers
 */
public record GradingCompletedV1(UUID submissionId, int attempt, String outcome, Map<String, Long> phases, List<Test> tests,
        List<String> ignoredFiles, List<String> canariesPassed, List<String> missing, List<String> unexpected,
        String buildLog, String logKey, String graderHost, String imageDigest, String workerVersion) {

    /** @param message may show what a hidden test checks, so candidates must not see it */
    public record Test(String id, String status, long durationMs, String message) {
    }
}
