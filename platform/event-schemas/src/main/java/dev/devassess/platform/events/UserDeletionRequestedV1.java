package dev.devassess.platform.events;

import java.time.Instant;
import java.util.UUID;

/** Sent when a user deletes their account (FR-3, design 06 §11). Services delete or anonymize their data. */
public record UserDeletionRequestedV1(UUID userId, Instant requestedAt) {
}
