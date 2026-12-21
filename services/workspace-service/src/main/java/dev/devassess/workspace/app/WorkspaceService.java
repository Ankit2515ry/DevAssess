package dev.devassess.workspace.app;

import dev.devassess.platform.web.ApiException;
import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import dev.devassess.workspace.infra.clients.AgentClient;
import dev.devassess.workspace.infra.persistence.NodeStore;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import dev.devassess.workspace.infra.redis.StreamTickets;
import java.util.List;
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
    private final StreamTickets tickets;

    WorkspaceService(SandboxStore sandboxes, NodeStore nodes, AgentClient agent, StreamTickets tickets) {
        this.tickets = tickets;
        this.sandboxes = sandboxes;
        this.nodes = nodes;
        this.agent = agent;
    }

    public Sandbox get(UUID sessionId, UUID userId) {
        return sandboxes.findBySession(sessionId).filter(s -> s.userId().equals(userId))
                .orElseThrow(WorkspaceService::notFound);
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "WORKSPACE_NOT_FOUND", "Workspace not found",
                "You have no workspace for this session.");
    }

    /** What the candidate changed, compared with the starter files. */
    public List<AgentClient.Difference> changes(UUID sessionId, UUID userId) {
        Sandbox sandbox = ready(sessionId, userId);
        return agent.changes(url(sandbox), sandbox.id());
    }

    public byte[] starterFile(UUID sessionId, UUID userId, String path) {
        Sandbox sandbox = ready(sessionId, userId);
        return agent.starterFile(url(sandbox), sandbox.id(), path);
    }

    /** @return the token for the address */
    public String createPreview(UUID sessionId, UUID userId, int port) {
        Sandbox sandbox = ready(sessionId, userId);
        return tickets.createPreview(sandbox, url(sandbox), port);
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

    /** Output and result arrive through the WebSocket. @return the id of the run */
    public UUID runTests(UUID sessionId, UUID userId) {
        Sandbox sandbox = ready(sessionId, userId);
        if (sandbox.visibleTestCommand() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_TEST_COMMAND", "No test command",
                    "This session is too old to run the tests. Please start a new one.");
        }
        UUID runId = UUID.randomUUID();
        agent.runTests(url(sandbox), sandbox.id(), runId, sandbox.visibleTestCommand());
        return runId;
    }

    public String streamTicket(UUID sessionId, UUID userId) {
        Sandbox sandbox = ready(sessionId, userId);
        return tickets.create(sandbox, url(sandbox));
    }

    /** For ai-assistant-service, which has already checked the owner. */
    public AgentClient.Tree tree(UUID sessionId) {
        Sandbox sandbox = ready(sandboxes.findBySession(sessionId).orElseThrow(WorkspaceService::notFound));
        return agent.tree(url(sandbox), sandbox.id());
    }

    /** The same for one file. */
    public byte[] read(UUID sessionId, String path) {
        Sandbox sandbox = ready(sandboxes.findBySession(sessionId).orElseThrow(WorkspaceService::notFound));
        return agent.read(url(sandbox), sandbox.id(), path).getBody();
    }

    /** For submission-service, which has already checked the owner. Can be repeated. */
    public AgentClient.Snapshot snapshot(UUID sessionId, UUID requestId, boolean freeze, boolean strict) {
        Sandbox sandbox = ready(sandboxes.findBySession(sessionId).orElseThrow(WorkspaceService::notFound));
        return agent.snapshot(url(sandbox), sandbox.id(), requestId, freeze, strict);
    }

    private Sandbox ready(UUID sessionId, UUID userId) {
        return ready(get(sessionId, userId));
    }

    private static Sandbox ready(Sandbox sandbox) {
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
