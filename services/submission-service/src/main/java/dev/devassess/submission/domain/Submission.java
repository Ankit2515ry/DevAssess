package dev.devassess.submission.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param idempotencyKey chosen by the browser; null if the timer made the submission
 * @param categoryScores JSON
 * @param contestId null outside of contests
 * @param resultAttempt the attempt whose result everybody sees; null if there is none yet
 * @param firstAttempt where the current round of attempts began; it moves when an administrator grades again
 * @param graderRevision of the hidden tests behind the result
 */
public record Submission(UUID id, UUID sessionId, UUID userId, UUID challengeVersionId, String stackProfile,
        SubmissionKind kind, SubmissionSource source, SubmissionStatus status, String phase, String failureReason,
        UUID idempotencyKey, int currentAttempt, BigDecimal score, BigDecimal maxScore, String categoryScores,
        List<String> ignoredFiles, List<String> integrityFlags, Instant submittedAt, Instant gradedAt, UUID contestId,
        Integer resultAttempt, int firstAttempt, Integer graderRevision) {
}
