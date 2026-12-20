package dev.devassess.agent;

import dev.devassess.platform.web.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Copies the work of each sandbox to S3 every 30 seconds, if something changed (design 03 §12).
 *
 * <p>It works a little like git: each changed file is stored once under the hash of its content (a
 * "blob"), and a small list, the manifest, says which file has which content. Files that are still
 * the same as in the starter are only named.
 */
@Component
class Autosaves {

    /** @param src starter or blob. @param mode 493 (rwxr-xr-x) or 420 (rw-r--r--) */
    record SavedFile(String path, String src, String sha256, long size, int mode) {
    }

    record Skipped(String path, String reason) {
    }

    /**
     * @param seq milliseconds since 1970, so a later manifest always has a larger number
     * @param complete false if some files could not be listed; then a missing file does not mean "deleted"
     */
    record Manifest(UUID sessionId, long seq, Instant createdAt, boolean complete, List<SavedFile> files,
            List<Skipped> skipped) {
    }

    /** @param manifestKey null while everything is the same as in the starter */
    record Saved(UUID sessionId, String manifestKey, Instant savedAt) {
    }

    private static final Logger log = LoggerFactory.getLogger(Autosaves.class);
    private static final int EXECUTABLE = 0755;
    private static final int NORMAL = 0644;

    private static final class State {

        private final ReentrantLock lock = new ReentrantLock();
        private final Set<String> uploaded = new HashSet<>();
        private List<WorkspaceFiles.Entry> last;
        private volatile Saved saved;
    }

    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final WorkspaceFiles files;
    private final S3Client s3;
    private final String bucket;
    private final JsonMapper json;

    Autosaves(WorkspaceFiles files, S3Client s3, AgentProperties agent, JsonMapper json) {
        this.files = files;
        this.s3 = s3;
        this.bucket = agent.s3().workspacesBucket();
        this.json = json;
    }

    /** The files were just unpacked: from now on, look for changes. */
    void begin(UUID sandbox, Saved from) throws IOException {
        State state = state(sandbox);
        state.lock.lock();
        try {
            remember(sandbox, state, from);
            state.last = files.tree(sandbox).entries();
        } finally {
            state.lock.unlock();
        }
    }

    /** What is stored in S3, or null for a sandbox without a session. */
    Saved saved(UUID sandbox) {
        return state(sandbox).saved;
    }

    void forget(UUID sandbox) throws IOException {
        states.remove(sandbox);
        Files.deleteIfExists(file(sandbox));
    }

    @Scheduled(fixedDelayString = "${devassess.agent.autosave-interval:30s}")
    void saveAll() throws IOException {
        for (UUID sandbox : files.all()) {
            Saved known = saved(sandbox);
            if (known == null || files.isFrozen(sandbox)) {
                continue;   // no session yet, or the final submission is stored already
            }
            try {
                save(sandbox, known.sessionId());
            } catch (IOException | RuntimeException e) {
                log.warn("Sandbox {} was not saved. Trying again soon: {}", sandbox, e.toString());
            }
        }
    }

    /** @return the newest saved state; it is complete when this returns */
    Saved save(UUID sandbox, UUID sessionId) throws IOException {
        State state = state(sandbox);
        state.lock.lock();
        try {
            WorkspaceFiles.Tree tree = files.tree(sandbox);
            if (state.saved != null && tree.entries().equals(state.last)) {
                return state.saved;
            }
            Instant now = Instant.now();
            List<SavedFile> saved = new ArrayList<>();
            List<Skipped> skipped = new ArrayList<>();
            for (WorkspaceFiles.Entry entry : tree.entries()) {
                if (entry.type().equals("directory")) {
                    continue;
                }
                if (entry.sha256() == null) {
                    skipped.add(new Skipped(entry.path(), entry.type().equals("file") ? "too large" : "not a file"));
                    continue;
                }
                int mode = entry.executable() ? EXECUTABLE : NORMAL;
                if (entry.change() == null) {
                    saved.add(new SavedFile(entry.path(), "starter", entry.sha256(), entry.size(), mode));
                    continue;
                }
                WorkspaceFiles.Content content;
                try {
                    content = files.read(sandbox, entry.path());   // it may have changed since we looked
                } catch (ApiException e) {
                    skipped.add(new Skipped(entry.path(), "not readable"));
                    continue;
                }
                upload(sessionId, state, content);
                saved.add(new SavedFile(entry.path(), "blob", content.sha256(), content.bytes().length, mode));
            }
            Manifest manifest = new Manifest(sessionId, now.toEpochMilli(), now, !tree.truncated(), saved,
                    skipped);
            String key = "sessions/" + sessionId + "/manifests/" + manifest.seq() + ".json";
            put(key, json.writeValueAsBytes(manifest));
            remember(sandbox, state, new Saved(sessionId, key, now));
            state.last = tree.entries();
            log.debug("Saved sandbox {} as {}", sandbox, key);
            return state.saved;
        } finally {
            state.lock.unlock();
        }
    }

    /**
     * Changes a workspace with fresh starter files into the saved state.
     */
    void restore(UUID sandbox, UUID sessionId, String manifestKey) throws IOException {
        Manifest manifest;
        try {
            manifest = json.readValue(get(manifestKey), Manifest.class);
        } catch (JacksonException e) {
            throw damaged("The manifest cannot be read.");
        }
        if (!sessionId.equals(manifest.sessionId())) {
            throw damaged("The manifest belongs to another session.");
        }
        Map<String, WorkspaceFiles.Entry> present = new HashMap<>();
        for (WorkspaceFiles.Entry entry : files.tree(sandbox).entries()) {
            if (entry.type().equals("file")) {
                present.put(entry.path(), entry);
            }
        }
        Set<String> wanted = new HashSet<>();
        manifest.files().forEach(file -> wanted.add(file.path()));
        manifest.skipped().forEach(file -> wanted.add(file.path()));
        for (WorkspaceFiles.Entry entry : present.values()) {
            if (manifest.complete() && !wanted.contains(entry.path())) {
                files.delete(sandbox, entry.path(), entry.sha256());
            }
        }
        for (SavedFile file : manifest.files()) {
            WorkspaceFiles.Entry now = present.get(file.path());
            boolean executable = (file.mode() & 0100) != 0;
            if (now != null && file.sha256().equals(now.sha256()) && now.executable() == executable) {
                continue;
            }
            byte[] bytes = now != null && file.sha256().equals(now.sha256())
                    ? files.read(sandbox, file.path()).bytes()
                    : get("sessions/" + sessionId + "/blobs/" + file.sha256());
            if (!WorkspaceFiles.sha256(bytes).equals(file.sha256())) {
                throw damaged("A saved file does not match its checksum.");
            }
            try {
                files.put(sandbox, file.path(), bytes, executable);
            } catch (ApiException e) {
                if (!e.code().equals("NOT_A_FILE")) {
                    throw e;
                }
                files.delete(sandbox, file.path(), null);   // the starter has a folder where now a file is
                files.put(sandbox, file.path(), bytes, executable);
            }
        }
        for (Skipped skipped : manifest.skipped()) {
            log.info("{} was not saved ({}), so sandbox {} does not have it", skipped.path(), skipped.reason(), sandbox);
        }
    }

    private void upload(UUID sessionId, State state, WorkspaceFiles.Content content) {
        if (!state.uploaded.contains(content.sha256())) {
            put("sessions/" + sessionId + "/blobs/" + content.sha256(), content.bytes());
            state.uploaded.add(content.sha256());
        }
    }

    private void put(String key, byte[] bytes) {
        try {
            s3.putObject(request -> request.bucket(bucket).key(key), RequestBody.fromBytes(bytes));
        } catch (SdkException e) {
            throw unavailable(e);
        }
    }

    private byte[] get(String key) {
        try {
            return s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray();
        } catch (NoSuchKeyException e) {
            throw damaged("A saved file is missing.");
        } catch (SdkException e) {
            throw unavailable(e);
        }
    }

    /** Also in a file next to the workspace, because this agent may be restarted. */
    private void remember(UUID sandbox, State state, Saved saved) throws IOException {
        Files.write(file(sandbox), json.writeValueAsBytes(saved));
        state.saved = saved;
    }

    private State state(UUID sandbox) {
        return states.computeIfAbsent(sandbox, id -> {
            State state = new State();
            try {
                if (Files.exists(file(id))) {
                    state.saved = json.readValue(Files.readAllBytes(file(id)), Saved.class);
                }
            } catch (IOException | JacksonException e) {
                log.warn("The notes about sandbox {} cannot be read: {}", id, e.toString());
            }
            return state;
        });
    }

    private Path file(UUID sandbox) {
        return files.root(sandbox).resolveSibling(sandbox + ".saved");
    }

    private static ApiException damaged(String detail) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "AUTOSAVE_DAMAGED", "Autosave damaged", detail);
    }

    private static ApiException unavailable(SdkException cause) {
        ApiException error = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE",
                "Storage unavailable", "Your files cannot be stored at the moment. Please try again soon.");
        error.initCause(cause);
        return error;
    }
}
