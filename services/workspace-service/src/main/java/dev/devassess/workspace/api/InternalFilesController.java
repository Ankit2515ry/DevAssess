package dev.devassess.workspace.api;

import dev.devassess.workspace.app.WorkspaceService;
import dev.devassess.workspace.infra.clients.AgentClient;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** For ai-assistant-service only, and only for reading. The gateway never routes /internal. */
@RestController
@RequestMapping("/internal/v1/sandboxes/by-session/{sessionId}")
@PreAuthorize("hasAuthority('SCOPE_workspace.read')")
class InternalFilesController {

    private final WorkspaceService workspaces;

    InternalFilesController(WorkspaceService workspaces) {
        this.workspaces = workspaces;
    }

    @GetMapping("/tree")
    AgentClient.Tree tree(@PathVariable UUID sessionId) {
        return workspaces.tree(sessionId);
    }

    @GetMapping("/file")
    ResponseEntity<byte[]> read(@PathVariable UUID sessionId, @RequestParam String path) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(workspaces.read(sessionId, path));
    }
}
