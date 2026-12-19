package dev.devassess.platform.events;

import java.util.UUID;

/** A user started a session. Carries everything needed to build the sandbox. */
public record SessionCreatedV1(UUID sessionId, UUID userId, String mode, UUID challengeVersionId,
        String stackProfile, String imageDigest, int reservationMb, int limitMb, String starterKey,
        String starterSha256) {
}
