package dev.devassess.assessment.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param freezeAt from then on the public ranking stands still; null = never
 * @param maxParticipants null = no limit
 * @param acceptedSubmissions how many results the final ranking needs
 */
public record Contest(UUID id, String slug, String title, Instant startsAt, Instant endsAt, Instant freezeAt,
        ContestStatus status, Integer maxParticipants, int acceptedSubmissions) {

    /** @param challengeVersionId fixed when the contest is created */
    public record Problem(UUID challengeVersionId, String challengeSlug, String title, List<String> stacks,
            String label, int points) {
    }

    public boolean started(Instant now) {
        return status != ContestStatus.CANCELLED && !now.isBefore(startsAt);
    }

    public boolean running(Instant now) {
        return started(now) && now.isBefore(endsAt);
    }
}
