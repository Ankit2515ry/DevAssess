package dev.devassess.platform.events;

import java.util.UUID;

/** A grader works on a job. It comes again when the next phase begins: build, then tests. */
public record GradingStartedV1(UUID submissionId, int attempt, String phase, String graderHost) {
}
