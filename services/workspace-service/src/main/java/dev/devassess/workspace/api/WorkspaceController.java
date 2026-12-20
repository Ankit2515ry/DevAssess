package dev.devassess.workspace.api;

import dev.devassess.platform.web.ApiException;
import dev.devassess.workspace.app.ContinuationService;
import dev.devassess.workspace.app.WorkspaceService;
import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import dev.devassess.workspace.infra.clients.AgentClient;
import dev.devassess.workspace.infra.redis.StreamTickets;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sessions/{sessionId}")
class WorkspaceController {

    private static final int MAX_FILE_BYTES = 5 * 1024 * 1024;

    /**
     * @param savedAt the newest autosave; null if nothing has changed yet
     * @param moving the host was lost, and the work is being moved to another one
     * @param movedAt when that was done the last time, with the work from movedSavedAt
     */
    record WorkspaceResponse(UUID sandboxId, SandboxState state, String failureReason, Instant savedAt,
            boolean moving, Instant movedAt, Instant movedSavedAt) {
    }

    record PreviewRequest(@Min(1024) @Max(65535) int port) {
    }

    record Preview(String url) {
    }

    record Move(@NotBlank String from, @NotBlank String to) {
    }

    record TestRun(UUID runId) {
    }

    /** @param expiresIn seconds */
    record StreamTicket(String ticket, String url, long expiresIn) {
    }

    private final WorkspaceService workspaces;
    private final ContinuationService continuation;
    private final String streamUrl;
    private final String previewUrl;

    WorkspaceController(WorkspaceService workspaces, ContinuationService continuation,
            @Value("${devassess.stream-url}") String streamUrl,
            @Value("${devassess.preview-url}") String previewUrl) {
        this.continuation = continuation;
        this.previewUrl = previewUrl;
        this.workspaces = workspaces;
        this.streamUrl = streamUrl;
    }

    @GetMapping("/workspace")
    WorkspaceResponse workspace(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        Sandbox sandbox = workspaces.get(sessionId, id(user));
        return new WorkspaceResponse(sandbox.id(), sandbox.state(), sandbox.failureReason(),
                sandbox.lastAutosaveAt(), sandbox.lostAt() != null, sandbox.movedAt(), sandbox.movedSavedAt());
    }

    /** The page calls this when it finds the workspace SUSPENDED. */
    @PostMapping("/workspace:resume")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void resume(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        continuation.resume(sessionId, id(user));
    }

    /** Deletes the work and starts again with the starter files. */
    @PostMapping("/workspace:reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void reset(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        continuation.reset(sessionId, id(user));
    }

    @PostMapping("/previews")
    @ResponseStatus(HttpStatus.CREATED)
    Preview preview(@PathVariable UUID sessionId, @Valid @RequestBody PreviewRequest request,
            @AuthenticationPrincipal Jwt user) {
        return new Preview(previewUrl.replace("{token}",
                workspaces.createPreview(sessionId, id(user), request.port())));
    }

    @GetMapping("/changes")
    List<AgentClient.Difference> changes(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        return workspaces.changes(sessionId, id(user));
    }

    /** A file as it was in the beginning. */
    @GetMapping("/starter/{*path}")
    ResponseEntity<byte[]> starterFile(@PathVariable UUID sessionId, @PathVariable String path,
            @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(workspaces.starterFile(sessionId, id(user), path.substring(1)));
    }

    @GetMapping("/tree")
    AgentClient.Tree tree(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        return workspaces.tree(sessionId, id(user));
    }

    /** The ETag is the version of the file. Send it back in If-Match to save the file. */
    @GetMapping("/files/{*path}")
    ResponseEntity<byte[]> read(@PathVariable UUID sessionId, @PathVariable String path,
            @AuthenticationPrincipal Jwt user) {
        ResponseEntity<byte[]> file = workspaces.read(sessionId, id(user), path.substring(1));
        // Never text/html: files are written by users, and this address shares the cookies of the page
        return ResponseEntity.ok().eTag(file.getHeaders().getETag())
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(file.getBody());
    }

    @PutMapping("/files/{*path}")
    ResponseEntity<Void> write(@PathVariable UUID sessionId, @PathVariable String path,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            HttpServletRequest request, @AuthenticationPrincipal Jwt user) throws IOException {
        byte[] bytes = request.getInputStream().readNBytes(MAX_FILE_BYTES + 1);
        if (bytes.length > MAX_FILE_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "File too large",
                    "The editor saves files up to 5 MB.");
        }
        ResponseEntity<Void> saved = workspaces.write(sessionId, id(user), path.substring(1), bytes, ifMatch);
        return ResponseEntity.status(saved.getStatusCode()).eTag(saved.getHeaders().getETag()).build();
    }

    @DeleteMapping("/files/{*path}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID sessionId, @PathVariable String path,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @AuthenticationPrincipal Jwt user) {
        workspaces.delete(sessionId, id(user), path.substring(1), ifMatch);
    }

    @PostMapping("/files:move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void move(@PathVariable UUID sessionId, @Valid @RequestBody Move request, @AuthenticationPrincipal Jwt user) {
        workspaces.move(sessionId, id(user), request.from(), request.to());
    }

    @PostMapping("/visible-tests:run")
    @ResponseStatus(HttpStatus.ACCEPTED)
    TestRun runTests(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        return new TestRun(workspaces.runTests(sessionId, id(user)));
    }

    /** The browser opens the URL as a WebSocket and sends the ticket as its first message. */
    @PostMapping("/stream-tickets")
    @ResponseStatus(HttpStatus.CREATED)
    StreamTicket streamTicket(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        return new StreamTicket(workspaces.streamTicket(sessionId, id(user)), streamUrl,
                StreamTickets.LIFETIME.toSeconds());
    }

    private static UUID id(Jwt user) {
        return UUID.fromString(user.getSubject());
    }
}
