package dev.devassess.platform.events;

import java.util.UUID;

/** @param reason a stable code such as NO_CAPACITY */
public record SandboxFailedV1(UUID sessionId, UUID sandboxId, String reason) {
}
