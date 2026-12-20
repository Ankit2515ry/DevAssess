package dev.devassess.platform.events;

import java.util.UUID;

/** Our platform could not grade. This is never the fault of the candidate. */
public record GradingFailedV1(UUID submissionId, int attempt, String reason, String graderHost) {
}
