package dev.devassess.platform.events;

import java.time.Instant;
import java.util.UUID;

/** The time of a session is over. Its work must be submitted now, also if the candidate is gone. */
public record SessionExpiredV1(UUID sessionId, UUID userId, String mode, UUID challengeVersionId,
        String stackProfile, Instant deadlineAt, UUID contestId) {
}
