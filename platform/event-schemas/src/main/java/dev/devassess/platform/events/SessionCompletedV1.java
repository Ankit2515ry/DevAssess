package dev.devassess.platform.events;

import java.util.UUID;

/** The session is over. Its sandbox is not needed any more. */
public record SessionCompletedV1(UUID sessionId, UUID userId) {
}
