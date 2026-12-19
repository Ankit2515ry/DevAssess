package dev.devassess.assessment.domain;

import java.time.Instant;
import java.util.UUID;

public record Session(UUID id, UUID userId, SessionMode mode, String challengeSlug, UUID challengeVersionId,
        String stackProfile, SessionStatus status, String failureReason, String aiPolicy, Instant createdAt,
        Instant startedAt, Instant deadlineAt, Instant endedAt) {
}
