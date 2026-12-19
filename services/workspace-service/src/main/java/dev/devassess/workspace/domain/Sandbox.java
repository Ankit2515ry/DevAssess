package dev.devassess.workspace.domain;

import java.time.Instant;
import java.util.UUID;

public record Sandbox(UUID id, UUID sessionId, UUID userId, String stackProfile, String imageDigest,
        String starterKey, String starterSha256, String nodeId, String containerId, SandboxState state,
        int reservedMb, int limitMb, Instant provisioningSince, String failureReason, String visibleTestCommand) {
}
