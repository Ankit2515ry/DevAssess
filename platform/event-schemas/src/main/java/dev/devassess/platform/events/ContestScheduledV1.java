package dev.devassess.platform.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A contest can be seen, and people can register.
 *
 * @param freezeAt from then on, the public ranking does not change; null means no freeze
 */
public record ContestScheduledV1(UUID contestId, String slug, String title, Instant startsAt, Instant freezeAt,
        Instant endsAt, List<Problem> problems) {

    /** @param label A, B, ... */
    public record Problem(UUID challengeVersionId, String label, int points) {
    }
}
