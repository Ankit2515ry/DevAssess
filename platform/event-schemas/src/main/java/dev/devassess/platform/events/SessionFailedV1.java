package dev.devassess.platform.events;

import java.util.UUID;

/** The session never became active. */
public record SessionFailedV1(UUID sessionId, UUID userId, String reason) {
}
