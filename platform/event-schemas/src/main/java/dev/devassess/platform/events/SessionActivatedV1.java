package dev.devassess.platform.events;

import java.time.Instant;
import java.util.UUID;

/** The sandbox is ready and the timer runs. */
public record SessionActivatedV1(UUID sessionId, UUID userId, Instant startedAt) {
}
