package dev.devassess.leaderboard.domain;

import java.time.Instant;
import java.util.UUID;

/** @param finalized the ranking cannot change any more */
public record Contest(UUID id, String slug, String title, Instant startsAt, Instant freezeAt, Instant endsAt,
        boolean finalized) {

    /** Everybody may see the results of submissions made before this time. */
    public Instant publicUntil() {
        return finalized || freezeAt == null ? FAR_FUTURE : freezeAt;
    }

    public boolean frozen(Instant now) {
        return !finalized && freezeAt != null && !now.isBefore(freezeAt);
    }

    public static final Instant FAR_FUTURE = Instant.parse("9999-01-01T00:00:00Z");
}
