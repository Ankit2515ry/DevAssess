package dev.devassess.agent;

import dev.devassess.platform.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

/** Only workspace-service calls this (design 03 §16). It checks who may use which sandbox. */
@RestController
@RequestMapping("/v1/sandboxes")
class SandboxController {

    record Create(@NotNull UUID sandboxId, @NotBlank String image, @Min(128) int memoryMb) {
    }

    record Created(String containerId) {
    }

    /** @param manifestKey the autosave to continue with, or null. @param savedAt when it was made */
    record Hydrate(@NotBlank String starterKey, @NotBlank String sha256, @NotNull UUID sessionId,
            String manifestKey, Instant savedAt) {
    }

    record Autosave(@NotNull UUID sessionId) {
    }

    record Move(@NotBlank String from, @NotBlank String to) {
    }

    record RunTests(@NotNull UUID runId, @NotBlank String command) {
    }

    /** @param requestId the id of the submission */
    record Snapshot(@NotNull UUID requestId, boolean freeze, boolean strict) {
    }

    private final VisibleTests tests;
    private final Snapshots snapshots;
    private final Sandboxes sandboxes;
    private final WorkspaceFiles files;
    private final Autosaves autosaves;
    private final Activity activity;

    SandboxController(Sandboxes sandboxes, WorkspaceFiles files, VisibleTests tests, Snapshots snapshots,
            Autosaves autosaves, Activity activity) {
        this.autosaves = autosaves;
        this.activity = activity;
        this.snapshots = snapshots;
        this.tests = tests;
        this.sandboxes = sandboxes;
        this.files = files;
    }

    @PostMapping
    Created create(@Valid @RequestBody Create request) throws IOException {
        return new Created(sandboxes.create(request.sandboxId(), request.image(), request.memoryMb()));
    }

    @PostMapping("/{id}/hydrate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void hydrate(@PathVariable UUID id, @Valid @RequestBody Hydrate request) throws IOException {
        sandboxes.hydrate(id, request.starterKey(), request.sha256(), request.sessionId(), request.manifestKey(),
                request.savedAt());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void destroy(@PathVariable UUID id) throws IOException {
        sandboxes.destroy(id);
        snapshots.forget(id);
    }

    /**
     * The last copy before a sandbox is suspended. Nothing runs any more while we copy, so the
     * copy is complete. The caller removes the sandbox afterwards.
     */
    @PostMapping("/{id}/autosaves")
    Autosaves.Saved autosave(@PathVariable UUID id, @Valid @RequestBody Autosave request) throws IOException {
        sandboxes.pause(id);
        try {
            return autosaves.save(id, request.sessionId());
        } catch (IOException | RuntimeException e) {
            sandboxes.resume(id);
            throw e;
        }
    }

    @GetMapping("/{id}/changes")
    List<WorkspaceFiles.Difference> changes(@PathVariable UUID id) throws IOException {
        return files.changes(id);
    }

    /** A file as it was in the beginning. */
    @GetMapping("/{id}/starter/{*path}")
    ResponseEntity<byte[]> starter(@PathVariable UUID id, @PathVariable String path) throws IOException {
        byte[] bytes = Files.exists(files.starterArchive(id))
                ? StarterArchive.read(Files.readAllBytes(files.starterArchive(id)), path.substring(1)) : null;
        if (bytes == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "File not found",
                    "The starter files have no file at this path.");
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).body(bytes);
    }

    @GetMapping("/{id}/tree")
    WorkspaceFiles.Tree tree(@PathVariable UUID id) throws IOException {
        return files.tree(id);
    }

    @GetMapping("/{id}/files/{*path}")
    ResponseEntity<byte[]> read(@PathVariable UUID id, @PathVariable String path) throws IOException {
        WorkspaceFiles.Content content = files.read(id, path.substring(1));
        return ResponseEntity.ok().eTag(content.sha256())
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(content.bytes());
    }

    @PutMapping("/{id}/files/{*path}")
    ResponseEntity<Void> write(@PathVariable UUID id, @PathVariable String path,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            HttpServletRequest request) throws IOException {
        byte[] bytes = request.getInputStream().readNBytes(WorkspaceFiles.MAX_FILE_BYTES + 1);
        if (bytes.length > WorkspaceFiles.MAX_FILE_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "File too large",
                    "The editor saves files up to 5 MB.");
        }
        activity.touch(id);
        WorkspaceFiles.Written written = files.write(id, path.substring(1), bytes, hash(ifMatch));
        return ResponseEntity.status(written.created() ? HttpStatus.CREATED : HttpStatus.NO_CONTENT)
                .eTag(written.sha256()).build();
    }

    @DeleteMapping("/{id}/files/{*path}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id, @PathVariable String path,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) throws IOException {
        activity.touch(id);
        files.delete(id, path.substring(1), hash(ifMatch));
    }

    @PostMapping("/{id}/files:move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void move(@PathVariable UUID id, @Valid @RequestBody Move request) throws IOException {
        activity.touch(id);
        files.move(id, request.from(), request.to());
    }

    @PostMapping("/{id}/snapshots")
    Snapshots.Stored snapshot(@PathVariable UUID id, @Valid @RequestBody Snapshot request) throws IOException {
        return snapshots.create(id, request.requestId(), request.freeze(), request.strict());
    }

    /** Answers at once. Output and result go to the open streams of the sandbox. */
    @PostMapping("/{id}/visible-tests:run")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void runTests(@PathVariable UUID id, @Valid @RequestBody RunTests request) {
        activity.touch(id);
        tests.run(id, request.runId(), request.command());
    }

    /** An ETag is the hash in quotes. */
    private static String hash(String etag) {
        return etag == null ? null : etag.replace("\"", "");
    }
}
