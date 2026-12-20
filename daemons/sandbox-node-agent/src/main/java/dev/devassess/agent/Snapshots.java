package dev.devassess.agent;

import dev.devassess.platform.web.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * Stores the files of a workspace in S3 for a submission (design 02 §8.5). The container is paused
 * meanwhile, so the archive shows one moment, not a mixture of two.
 */
@Component
class Snapshots {

    /** @param key in the workspaces bucket */
    record Stored(String key, String sha256, long bytes) {
    }

    private final Sandboxes sandboxes;
    private final WorkspaceFiles files;
    private final S3Client s3;
    private final String bucket;
    private final Map<UUID, Lock> locks = new ConcurrentHashMap<>();

    Snapshots(Sandboxes sandboxes, WorkspaceFiles files, S3Client s3, AgentProperties agent) {
        this.sandboxes = sandboxes;
        this.files = files;
        this.s3 = s3;
        this.bucket = agent.s3().workspacesBucket();
    }

    /**
     * Can be repeated with the same request id: then it returns the archive that is already stored.
     * One at a time for each workspace: otherwise the first one that is ready would let the container
     * go on while another one is still reading the files.
     *
     * @param freeze nobody can change the files afterwards; for the final submission
     * @param strict refuse if a file is too large. Otherwise such files are left out, because after
     *     the deadline nobody can delete them any more.
     */
    Stored create(UUID sandbox, UUID requestId, boolean freeze, boolean strict) throws IOException {
        Lock lock = locks.computeIfAbsent(sandbox, id -> new ReentrantLock());
        lock.lock();
        try {
            return createAlone(sandbox, requestId, freeze, strict);
        } finally {
            lock.unlock();
        }
    }

    /** The workspace is gone. */
    void forget(UUID sandbox) {
        locks.remove(sandbox);
    }

    private Stored createAlone(UUID sandbox, UUID requestId, boolean freeze, boolean strict) throws IOException {
        String key = "submissions/" + requestId + ".tar.zst";
        Stored existing = find(key);
        if (existing != null) {
            return existing;
        }
        if (!Files.isDirectory(files.root(sandbox))) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SANDBOX_NOT_FOUND", "Sandbox not found",
                    "This host does not have the workspace.");
        }
        boolean wasFrozen = files.isFrozen(sandbox);
        if (freeze) {
            files.freeze(sandbox);
        }
        boolean stored = false;
        Path archive = null;
        try {
            sandboxes.pause(sandbox);
            archive = files.pack(sandbox, strict);
            if (!freeze && !wasFrozen) {
                sandboxes.resume(sandbox);   // the upload does not need to stop the candidate
            }
            Stored result = upload(key, archive);
            stored = true;
            return result;
        } finally {
            if (archive != null) {
                Files.deleteIfExists(archive);
            }
            if (!stored && !wasFrozen) {
                files.unfreeze(sandbox);
                sandboxes.resume(sandbox);
            }
        }
    }

    private Stored upload(String key, Path archive) throws IOException {
        Stored result = new Stored(key, WorkspaceFiles.sha256(Files.readAllBytes(archive)), Files.size(archive));
        try {
            s3.putObject(request -> request.bucket(bucket).key(key).metadata(Map.of("sha256", result.sha256())),
                    archive);
        } catch (SdkException e) {
            throw unavailable(e);
        }
        return result;
    }

    private Stored find(String key) {
        try {
            HeadObjectResponse head = s3.headObject(request -> request.bucket(bucket).key(key));
            return new Stored(key, head.metadata().get("sha256"), head.contentLength());
        } catch (NoSuchKeyException e) {
            return null;
        } catch (SdkException e) {
            throw unavailable(e);
        }
    }

    private static ApiException unavailable(SdkException cause) {
        ApiException error = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE",
                "Storage unavailable", "Your files cannot be stored at the moment. Please try again soon.");
        error.initCause(cause);
        return error;
    }
}
