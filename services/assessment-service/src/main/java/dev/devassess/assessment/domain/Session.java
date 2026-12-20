package dev.devassess.assessment.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * @param timeCreditSeconds time that we gave back, because our computers failed; already part of deadlineAt
 * @param contestId null outside of contests
 * @param recorded the user agreed that the work is recorded for a review; never in practice
 * @param sandboxLostAt set while the workspace is moved to another host; the clock stands still
 */
public record Session(UUID id, UUID userId, SessionMode mode, String challengeSlug, UUID challengeVersionId,
        String stackProfile, SessionStatus status, String failureReason, String aiPolicy, Instant createdAt,
        Integer timeLimitSeconds, Instant startedAt, Instant deadlineAt, Instant endedAt,
        int timeCreditSeconds, Instant sandboxLostAt, UUID contestId, String contestSlug, boolean recorded) {
}
