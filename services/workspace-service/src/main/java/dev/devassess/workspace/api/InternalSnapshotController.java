package dev.devassess.workspace.api;

import dev.devassess.workspace.app.WorkspaceService;
import dev.devassess.workspace.infra.clients.AgentClient;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** For submission-service only. The gateway never routes /internal. */
@RestController
class InternalSnapshotController {

    /**
     * @param requestId the id of the submission; the same id always gives the same archive
     * @param freeze nobody can change the files afterwards
     * @param strict refuse files that are too large instead of leaving them out
     */
    record SnapshotRequest(@NotNull UUID requestId, boolean freeze, boolean strict) {
    }

    private final WorkspaceService workspaces;

    InternalSnapshotController(WorkspaceService workspaces) {
        this.workspaces = workspaces;
    }

    @PostMapping("/internal/v1/sandboxes/by-session/{sessionId}/snapshots")
    @PreAuthorize("hasAuthority('SCOPE_workspace.snapshots')")
    AgentClient.Snapshot snapshot(@PathVariable UUID sessionId, @Valid @RequestBody SnapshotRequest request) {
        return workspaces.snapshot(sessionId, request.requestId(), request.freeze(), request.strict());
    }
}
