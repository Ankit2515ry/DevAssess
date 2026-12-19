package dev.devassess.workspace.app;

import dev.devassess.platform.web.ApiException;
import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import dev.devassess.workspace.infra.clients.AgentClient;
import dev.devassess.workspace.infra.persistence.NodeStore;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

/** Access to files for the owner of a session. Each method checks the owner first. */
@Service
public class WorkspaceService {

    private final SandboxStore sandboxes;
    private final NodeStore nodes;
    private final AgentClient agent;

    WorkspaceService(SandboxStore sandboxes, NodeStore nodes, AgentClient agent) {
        this.sandboxes = sandboxes;
        this.nodes = nodes;
        this.agent = agent;
    }

    public Sandbox get(UUID sessionId, UUID userId) {
        return sandboxes.findBySession(sessionId).filter(s -> s.userId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "WORKSPACE_NOT_FOUND",
                        "Workspace not found", "You have no workspace for this session."));
    }

    public AgentClient.Tree tree(UUID sessionId, UUID userId) {
        Sandbox sandbox = ready(sessionId, userId);
        return agent.tree(url(sandbox), sandbox.id());
    }

    public ResponseEntity<byte[]> read(UUID sessionId, UUID userId, String path) {
        Sandbox sandbox = ready(sessionId, userId);
        return agent.read(url(sandbox), sandbox.id(), path);
    }

    public ResponseEntity<Void> write(UUID sessionId, UUID userId, String path, byte[] bytes, String ifMatch) {
        Sandbox sandbox = ready(sessionId, userId);
        return agent.write(url(sandbox), sandbox.id(), path, bytes, ifMatch);
    }

    public void delete(UUID sessionId, UUID userId, String path, String ifMatch) {
        Sandbox sandbox = ready(sessionId, userId);
        agent.delete(url(sandbox), sandbox.id(), path, ifMatch);
    }

    public void move(UUID sessionId, UUID userId, String from, String to) {
        Sandbox sandbox = ready(sessionId, userId);
        agent.move(url(sandbox), sandbox.id(), from, to);
    }

    private Sandbox ready(UUID sessionId, UUID userId) {
        Sandbox sandbox = get(sessionId, userId);
        if (sandbox.state() != SandboxState.READY) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKSPACE_NOT_READY", "Workspace not ready",
                    "The workspace is " + sandbox.state() + ", so its files are not available.");
        }
        return sandbox;
    }

    private String url(Sandbox sandbox) {
        return nodes.agentUrl(sandbox.nodeId()).orElseThrow();
    }
}
