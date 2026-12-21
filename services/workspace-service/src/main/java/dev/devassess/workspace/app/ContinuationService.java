package dev.devassess.workspace.app;

import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.SandboxFailedV1;
import dev.devassess.platform.events.SandboxLostV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import dev.devassess.workspace.infra.persistence.NodeStore;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Everything that gives a running session another sandbox: resume, reset, and the loss of a host.
 * The new sandbox always has a new id. So if an old host comes back, its containers have ids that
 * nobody uses any more, and they are simply removed (ADR-033).
 */
@Service
public class ContinuationService {

    private static final Logger log = LoggerFactory.getLogger(ContinuationService.class);

    private final SandboxStore sandboxes;
    private final NodeStore nodes;
    private final Outbox outbox;

    ContinuationService(SandboxStore sandboxes, NodeStore nodes, Outbox outbox) {
        this.sandboxes = sandboxes;
        this.nodes = nodes;
        this.outbox = outbox;
    }

    /** The candidate is back. Does nothing if the workspace is not suspended, so it can be repeated. */
    @Transactional
    public void resume(UUID sessionId, UUID userId) {
        Sandbox old = live(sessionId, userId);
        if (old.state() == SandboxState.SUSPENDED && sandboxes.end(old.id(), old.state(), SandboxState.DESTROYED)) {
            sandboxes.start(old.next(UuidV7.create(), old.lastManifestKey(), old.lastAutosaveAt(), null));
        }
    }

    /** Back to the starter files. The old work stays in S3 for some time, but nobody sees it any more. */
    @Transactional
    public void reset(UUID sessionId, UUID userId) {
        Sandbox old = live(sessionId, userId);
        boolean ended = switch (old.state()) {
            case READY -> sandboxes.end(old.id(), old.state(), SandboxState.DESTROYING);   // its host removes it
            case SUSPENDED -> sandboxes.end(old.id(), old.state(), SandboxState.DESTROYED);
            default -> false;
        };
        if (!ended) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKSPACE_NOT_READY", "Workspace not ready",
                    "The workspace is " + old.state() + ". Please wait a moment, then try again.");
        }
        sandboxes.start(old.next(UuidV7.create(), null, null, null));
        log.info("Session {} starts again with the starter files", old.sessionId());
    }

    /** One sandbox whose host is DOWN gets a new place. @return false if there is none */
    @Transactional
    public boolean recoverOne() {
        Sandbox old = sandboxes.nextOnLostHost().orElse(null);
        if (old == null) {
            return false;
        }
        nodes.release(old.nodeId(), old.reservedMb());
        if (old.sessionId() == null || old.state() == SandboxState.DESTROYING) {
            // Nobody needs it. If the host comes back, the container is an orphan and is removed
            sandboxes.end(old.id(), old.state(), SandboxState.DESTROYED);
        } else if (old.state() == SandboxState.SUSPENDING) {
            sandboxes.suspended(old.id(), null);   // the last autosave has to be enough
        } else {
            boolean wasUsed = old.state() == SandboxState.READY || old.continued();
            // If it was already on the way from another lost host, the clock has been stopped since then
            Instant lostAt = !wasUsed ? null : old.lostAt() != null ? old.lostAt()
                    : nodes.find(old.nodeId()).map(NodeStore.Node::lastHeartbeatAt).orElseGet(Instant::now);
            sandboxes.end(old.id(), old.state(), SandboxState.LOST);
            Sandbox next = old.next(UuidV7.create(), old.lastManifestKey(), old.lastAutosaveAt(), lostAt);
            sandboxes.start(wasUsed ? next : first(next));
            if (wasUsed) {
                outbox.add(Topics.SANDBOX_EVENTS, old.sessionId(), "sandbox", old.id(),
                        new SandboxLostV1(old.sessionId(), old.id(), lostAt));
            }
            log.warn("Sandbox {} was on the lost host {}. Session {} gets a new one, saved at {}", old.id(),
                    old.nodeId(), old.sessionId(), old.lastAutosaveAt());
        }
        return true;
    }

    /** The candidate has not seen it yet, so this is still the first sandbox of the session. */
    private static Sandbox first(Sandbox s) {
        return new Sandbox(s.id(), s.sessionId(), s.userId(), s.stackProfile(), s.imageDigest(), s.starterKey(),
                s.starterSha256(), null, null, s.state(), s.reservedMb(), s.limitMb(), null, null,
                s.visibleTestCommand(), s.practice(), false, null, null, null, null, null, null, null,
                s.recorded());
    }

    /** An administrator ends a sandbox, and with it the session. */
    @Transactional
    public void kill(UUID sandboxId, UUID admin) {
        Sandbox sandbox = sandboxes.find(sandboxId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "SANDBOX_NOT_FOUND", "Sandbox not found", "There is no sandbox with this id."));
        boolean over = switch (sandbox.state()) {
            case DESTROYING, DESTROYED, FAILED, LOST -> true;
            default -> false;
        };
        if (over || !sandboxes.end(sandboxId, sandbox.state(), SandboxState.DESTROYING)) {
            throw new ApiException(HttpStatus.CONFLICT, "SANDBOX_NOT_RUNNING", "Sandbox not running",
                    "The sandbox is " + sandbox.state() + ". Load the list again.");
        }
        log.warn("An administrator ended sandbox {} of session {}", sandboxId, sandbox.sessionId());
        outbox.add(Topics.AUDIT_EVENTS, admin, "sandbox", sandboxId,
                new AuditRecordedV1(admin, "SANDBOX_KILLED", "sandbox/" + sandboxId, null,
                        sandbox.sessionId() == null ? Map.of() : Map.of("sessionId", sandbox.sessionId().toString())));
        if (sandbox.sessionId() != null) {
            outbox.add(Topics.SANDBOX_EVENTS, sandbox.sessionId(), "sandbox", sandboxId,
                    new SandboxFailedV1(sandbox.sessionId(), sandboxId, "ENDED_BY_ADMIN"));
        }
    }

    private Sandbox live(UUID sessionId, UUID userId) {
        return sandboxes.lockLive(sessionId).filter(s -> s.userId().equals(userId))
                .orElseThrow(WorkspaceService::notFound);
    }
}
