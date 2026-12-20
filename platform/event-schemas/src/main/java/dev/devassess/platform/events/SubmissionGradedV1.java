package dev.devassess.platform.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** @param integrityReview somebody changed the results; a person has to look */
public record SubmissionGradedV1(UUID submissionId, UUID sessionId, UUID userId, UUID challengeVersionId, String kind,
        int attempt, BigDecimal score, BigDecimal maxScore, boolean integrityReview, Instant gradedAt) {
}
