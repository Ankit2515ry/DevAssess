package dev.devassess.platform.events;

import java.util.UUID;

/**
 * A user started a session. Carries everything needed to build the sandbox.
 *
 * @param visibleTestCommand null in events from before batch 1C
 * @param contestSlug null outside of contests
 * @param recorded the user agreed that the work is recorded for a review; null in events from before batch 5B
 */
public record SessionCreatedV1(UUID sessionId, UUID userId, String mode, UUID challengeVersionId,
        String stackProfile, String imageDigest, int reservationMb, int limitMb, String starterKey,
        String starterSha256, String visibleTestCommand, String challengeSlug, String contestSlug,
        Boolean recorded) {
}
