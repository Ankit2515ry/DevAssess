package dev.devassess.platform.events;

import java.util.List;
import java.util.UUID;

/**
 * Everything a grader needs. Graders have no database and call no other service, so a job can wait
 * in Kafka while the rest of the platform is down.
 *
 * @param runnerImageDigest the image with the black-box tests, or null
 * @param expectedTests ids that must appear in the report
 */
public record GradingJobRequestedV1(UUID submissionId, int attempt, String challengeSlug, String stackProfile,
        String imageDigest, File starter, File archive, File hiddenTests, int graderRevision, List<String> editable,
        List<String> deny, Commands commands, String runnerImageDigest, App app, List<String> expectedTests,
        List<String> canaries) {

    /** A file in S3. The checksum shows whether it is complete and unchanged. */
    public record File(String key, String sha256) {
    }

    /** @param mode IN_PROCESS, BLACK_BOX or BOTH */
    public record Commands(String mode, String build, String test, String start, String reports,
            int timeoutSeconds) {
    }

    public record App(int port, String healthPath, int startTimeoutSeconds) {
    }
}
