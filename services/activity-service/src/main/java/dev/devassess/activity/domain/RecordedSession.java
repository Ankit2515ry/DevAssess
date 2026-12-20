package dev.devassess.activity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * @param startedAt null until the workspace is ready
 * @param endedAt null while somebody works in it
 */
public record RecordedSession(UUID id, UUID userId, String mode, String challengeSlug, String stackProfile,
        String contestSlug, Instant createdAt, Instant startedAt, Instant endedAt) {

    /** How long the recording is kept (design 05 §3). MongoDB deletes it by itself after that. */
    public static Duration retention(String mode) {
        return Duration.ofDays("CONTEST".equals(mode) ? 180 : 365);
    }
}
