package dev.devassess.platform.events;

import java.time.Instant;
import java.util.UUID;

/** Somebody wants to take part in a contest. */
public record RegistrationCreatedV1(UUID contestId, UUID userId, Instant registeredAt) {
}
