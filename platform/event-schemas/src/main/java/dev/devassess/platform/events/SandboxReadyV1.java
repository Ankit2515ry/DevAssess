package dev.devassess.platform.events;

import java.util.UUID;

public record SandboxReadyV1(UUID sessionId, UUID sandboxId) {
}
