package dev.devassess.platform.events;

import java.util.UUID;

/**
 * The files are back, in a new sandbox on another host.
 *
 * @param downtimeSeconds how long the candidate could not work; a timed session gets it back
 */
public record SandboxRestoredV1(UUID sessionId, UUID sandboxId, long downtimeSeconds) {
}
