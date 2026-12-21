package dev.devassess.workspace.api;

import dev.devassess.platform.web.ApiException;
import dev.devassess.workspace.app.ContinuationService;
import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import dev.devassess.workspace.infra.persistence.NodeStore;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For the operations page (FR-27). */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
class AdminController {

    /** No user id: an administrator does not need to know who works on what. */
    record SandboxRow(UUID id, UUID sessionId, SandboxState state, String stackProfile, String nodeId, int reservedMb,
            boolean practice, Instant createdAt, Instant lastActivityAt, Instant savedAt, String failureReason) {

        static SandboxRow of(Sandbox s) {
            return new SandboxRow(s.id(), s.sessionId(), s.state(), s.stackProfile(), s.nodeId(), s.reservedMb(),
                    s.practice(), s.createdAt(), s.lastActivityAt(), s.lastAutosaveAt(), s.failureReason());
        }
    }

    record Target(@Min(0) @Max(20) int target) {
    }

    private final NodeStore nodes;
    private final SandboxStore sandboxes;
    private final ContinuationService continuation;

    AdminController(NodeStore nodes, SandboxStore sandboxes, ContinuationService continuation) {
        this.nodes = nodes;
        this.sandboxes = sandboxes;
        this.continuation = continuation;
    }

    @GetMapping("/nodes")
    List<NodeStore.Node> nodes() {
        return nodes.list();
    }

    /** @param state without it, all that are not finished */
    @GetMapping("/sandboxes")
    List<SandboxRow> sandboxes(@RequestParam(required = false) SandboxState state) {
        return sandboxes.list(state, 200).stream().map(SandboxRow::of).toList();
    }

    @PostMapping("/sandboxes/{id}:kill")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void kill(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        continuation.kill(id, UUID.fromString(user.getSubject()));
    }

    @GetMapping("/warm-pools")
    List<SandboxStore.Pool> pools() {
        return sandboxes.pools();
    }

    @PutMapping("/warm-pools/{stackProfile}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setTarget(@PathVariable String stackProfile, @Valid @RequestBody Target request) {
        if (!sandboxes.setTarget(stackProfile, request.target())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "STACK_NOT_FOUND", "Stack not found",
                    "This stack was not used yet. Start one session with it first.");
        }
    }
}
