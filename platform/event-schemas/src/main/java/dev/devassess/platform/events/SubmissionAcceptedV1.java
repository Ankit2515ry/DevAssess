package dev.devassess.platform.events;

import java.time.Instant;
import java.util.UUID;

/**
 * The files are safe in S3.
 *
 * @param kind MANUAL or FINAL
 * @param source USER or AUTO_EXPIRY
 * @param contestId null outside of contests
 */
public record SubmissionAcceptedV1(UUID submissionId, UUID sessionId, UUID userId, UUID challengeVersionId,
        String kind, String source, Instant submittedAt, UUID contestId) {
}
