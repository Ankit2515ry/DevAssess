package dev.devassess.platform.events;

import java.util.UUID;

/** Grading did not work after several attempts. People have to look at our platform. */
public record SubmissionFailedV1(UUID submissionId, UUID sessionId, UUID userId, String kind, String reason) {
}
