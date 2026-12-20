package dev.devassess.platform.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * An administrator had a submission graded again, and this is its result now (design 04 §14).
 *
 * @param scoreBefore null if it had no result before
 * @param contestId null outside of contests
 */
public record SubmissionRegradedV1(UUID submissionId, UUID sessionId, UUID userId, UUID challengeVersionId,
        String kind, int attempt, BigDecimal scoreBefore, BigDecimal score, BigDecimal maxScore,
        boolean integrityReview, Instant gradedAt, UUID contestId) {
}
