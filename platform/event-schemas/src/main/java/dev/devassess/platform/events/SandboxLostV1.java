package dev.devassess.platform.events;

import java.time.Instant;
import java.util.UUID;

/**
 * The host of a sandbox stopped answering. A new sandbox is on its way.
 *
 * @param lostAt the last sign of life of the host; from then on the candidate could not work
 */
public record SandboxLostV1(UUID sessionId, UUID sandboxId, Instant lostAt) {
}
