package dev.devassess.workspace.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * @param sessionId null while it is WARM, as are userId and the starter
 * @param practice practice sandboxes are suspended when nobody uses them
 * @param recorded the terminal commands are recorded for a review
 * @param continued the session had a sandbox before, so a problem now must not end the session
 * @param lastManifestKey the newest autosave; null means: start with the starter files
 * @param lostAt set while the work is being moved away from a lost host
 * @param movedAt set when that was done
 * @param movedSavedAt the work that was restored is from this moment
 */
public record Sandbox(UUID id, UUID sessionId, UUID userId, String stackProfile, String imageDigest,
        String starterKey, String starterSha256, String nodeId, String containerId, SandboxState state,
        int reservedMb, int limitMb, Instant provisioningSince, String failureReason, String visibleTestCommand,
        boolean practice, boolean continued, String lastManifestKey, Instant lastAutosaveAt, Instant lastActivityAt,
        Instant lostAt, Instant movedAt, Instant movedSavedAt, Instant createdAt,
        boolean recorded) {

    /** The next sandbox of the same session. @param manifestKey null to begin with the starter files */
    public Sandbox next(UUID newId, String manifestKey, Instant savedAt, Instant newLostAt) {
        return new Sandbox(newId, sessionId, userId, stackProfile, imageDigest, starterKey, starterSha256, null, null,
                SandboxState.CREATING, reservedMb, limitMb, null, null, visibleTestCommand, practice, true,
                manifestKey, savedAt, null, newLostAt, null, null, null, recorded);
    }
}
