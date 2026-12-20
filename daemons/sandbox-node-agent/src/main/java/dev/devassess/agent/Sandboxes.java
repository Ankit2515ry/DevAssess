package dev.devassess.agent;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.exception.ConflictException;
import com.github.dockerjava.api.exception.DockerException;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.exception.NotModifiedException;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.Ulimit;
import com.github.dockerjava.api.model.Volume;
import dev.devassess.platform.web.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * Creates and removes sandboxes. Every method can be called again with the same id: it then
 * finishes or repeats the work without harm. Docker itself remembers the containers, through
 * labels, so a restart of this agent loses nothing.
 */
@Component
class Sandboxes {

    private static final Logger log = LoggerFactory.getLogger(Sandboxes.class);
    private static final String LABEL = "rj.sandbox";
    private static final long MB = 1024 * 1024;

    record Running(UUID id, boolean running, Instant createdAt) {
    }

    private final DockerClient docker;
    private final S3Client s3;
    private final WorkspaceFiles files;
    private final AgentProperties agent;
    private final String user;
    private final StreamHub hub;
    private final Autosaves autosaves;
    private final Activity activity;

    Sandboxes(DockerClient docker, S3Client s3, WorkspaceFiles files, AgentProperties agent, StreamHub hub,
            Autosaves autosaves, Activity activity) throws IOException {
        this.autosaves = autosaves;
        this.activity = activity;
        this.hub = hub;
        this.docker = docker;
        this.s3 = s3;
        this.files = files;
        this.agent = agent;
        int uid = (int) Files.getAttribute(Path.of("/proc/self"), "unix:uid");
        int gid = (int) Files.getAttribute(Path.of("/proc/self"), "unix:gid");
        if (uid == 0) {
            // As root, new files would need another owner (design 03 §8.2). That comes with AWS.
            throw new IllegalStateException("The node agent cannot run as root yet (ADR-024)");
        }
        this.user = uid + ":" + gid;
        if (!"runsc".equals(agent.runtime())) {
            log.warn("Sandboxes use {} and are NOT isolated safely. Run only your own code.", agent.runtime());
        }
    }

    /** @return the container id */
    String create(UUID id, String image, int memoryMb) throws IOException {
        files.createRoot(id);
        String name = name(id);
        try {
            InspectContainerResponse existing = docker.inspectContainerCmd(name).exec();
            if (!Boolean.TRUE.equals(existing.getState().getRunning())) {
                start(existing.getId());
            }
            return existing.getId();
        } catch (NotFoundException e) {
            // the normal case: it does not exist yet
        }
        String container;
        try {
            container = docker.createContainerCmd(image)
                    .withName(name)
                    .withHostConfig(limits(id, memoryMb))
                    .withUser(user)
                    .withWorkingDir("/workspace")
                    .withHostName("sandbox")
                    .withEnv("HOME=/home/runner")
                    .withLabels(Map.of(LABEL, id.toString(), "rj.node", agent.nodeId()))
                    .withCmd("sleep", "infinity")
                    .exec().getId();
        } catch (ConflictException e) {
            container = name;   // a second request created it at the same moment
        } catch (NotFoundException e) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "IMAGE_NOT_AVAILABLE", "Image not available",
                    "This host does not have the image of the stack.");
        }
        start(container);
        return docker.inspectContainerCmd(container).exec().getId();
    }

    /**
     * Puts the files into the workspace, once: the starter files, and then the saved work on top.
     *
     * @param manifestKey the autosave to continue with, or null for a fresh start
     */
    void hydrate(UUID id, String starterKey, String sha256, UUID sessionId, String manifestKey, Instant savedAt)
            throws IOException {
        if (!Files.isDirectory(files.root(id))) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SANDBOX_NOT_FOUND", "Sandbox not found",
                    "Create the sandbox first.");
        }
        Path done = marker(id);
        if (Files.exists(done)) {
            return;   // never overwrite the candidate's work
        }
        byte[] archive = download(starterKey);
        if (!WorkspaceFiles.sha256(archive).equals(sha256)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "STARTER_DAMAGED", "Starter damaged",
                    "The starter files do not match their checksum.");
        }
        StarterArchive.unpack(archive, id, files);
        if (!files.knowsStarter(id)) {   // a second try after a crash would already see restored files
            files.rememberStarter(id);
        }
        Files.write(files.starterArchive(id), archive);
        if (manifestKey != null) {
            autosaves.restore(id, sessionId, manifestKey);
        }
        autosaves.begin(id, new Autosaves.Saved(sessionId, manifestKey, savedAt));
        activity.touch(id);
        Files.createFile(done);
    }

    void destroy(UUID id) throws IOException {
        hub.sandboxGone(id);
        try {
            docker.removeContainerCmd(name(id)).withForce(true).withRemoveVolumes(true).exec();
        } catch (NotFoundException e) {
            // already gone
        }
        files.deleteRoot(id);
        Files.deleteIfExists(marker(id));
        autosaves.forget(id);
        activity.forget(id);
    }

    List<Running> list() {
        return docker.listContainersCmd().withShowAll(true)
                .withLabelFilter(Map.of("rj.node", agent.nodeId())).exec().stream()
                .map(c -> new Running(UUID.fromString(c.getLabels().get(LABEL)),
                        "running".equals(c.getState()) || "paused".equals(c.getState()),
                        Instant.ofEpochSecond(c.getCreated())))
                .toList();
    }

    /** Design 03 §14 explains each of these settings. */
    private HostConfig limits(UUID id, int memoryMb) {
        return HostConfig.newHostConfig()
                .withRuntime(agent.runtime())
                .withNetworkMode(agent.network())
                .withNanoCPUs(2_000_000_000L)                   // at most 2 processors
                .withCpuShares(512)
                .withMemory(memoryMb * MB)
                .withMemorySwap(memoryMb * MB)                  // the same value means: no swap
                .withPidsLimit(512L)                            // stops fork bombs
                .withUlimits(List.of(new Ulimit("nofile", 4096L, 4096L)))
                .withCapDrop(Capability.ALL)
                .withSecurityOpts(List.of("no-new-privileges"))
                .withReadonlyRootfs(true)
                .withTmpFs(Map.of("/tmp", "rw,nosuid,mode=1777,size=512m",
                        "/home/runner", "rw,nosuid,mode=1777,size=256m"))
                .withBinds(new Bind(files.root(id).toString(), new Volume("/workspace")))
                .withInit(true);                                // cleans up finished processes
    }

    private void start(String container) {
        try {
            docker.startContainerCmd(container).exec();
        } catch (NotModifiedException e) {
            // it runs already
        }
    }

    private byte[] download(String key) throws IOException {
        try (var object = s3.getObject(request -> request.bucket(agent.s3().contentBucket()).key(key))) {
            byte[] bytes = object.readNBytes(StarterArchive.MAX_BYTES + 1);
            if (bytes.length > StarterArchive.MAX_BYTES) {
                object.abort();
                throw new IOException("The starter archive is too large");
            }
            return bytes;
        } catch (NoSuchKeyException | NoSuchBucketException e) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "STARTER_NOT_FOUND", "Starter not found",
                    "The starter files of this challenge are missing.");
        } catch (SdkException e) {
            throw new IOException("Could not read from S3", e);
        }
    }

    boolean isRunning(UUID id) {
        try {
            var state = docker.inspectContainerCmd(name(id)).exec().getState();
            return Boolean.TRUE.equals(state.getRunning()) && !Boolean.TRUE.equals(state.getPaused());
        } catch (NotFoundException e) {
            return false;
        }
    }

    /** Stops all programs of the sandbox in the middle of what they do, until {@link #resume}. */
    void pause(UUID id) {
        if (isRunning(id)) {
            docker.pauseContainerCmd(name(id)).exec();
        }
    }

    void resume(UUID id) {
        try {
            if (Boolean.TRUE.equals(docker.inspectContainerCmd(name(id)).exec().getState().getPaused())) {
                docker.unpauseContainerCmd(name(id)).exec();
            }
        } catch (NotFoundException e) {
            // it was removed meanwhile
        }
    }

    /** If this agent was stopped in the middle of a snapshot, the sandbox would stay paused forever. */
    @EventListener(ApplicationReadyEvent.class)
    void resumeLeftovers() {
        for (Running sandbox : list()) {
            if (!files.isFrozen(sandbox.id())) {
                resume(sandbox.id());
            }
        }
    }

    /** Runs a short command in the container and waits for it. Errors do not matter to the caller. */
    void execute(UUID id, String... command) {
        try {
            String exec = docker.execCreateCmd(name(id)).withUser(user).withAttachStdout(true)
                    .withAttachStderr(true).withCmd(command).exec().getId();
            docker.execStartCmd(exec).exec(new ResultCallback.Adapter<Frame>()).awaitCompletion(5, TimeUnit.SECONDS);
        } catch (DockerException e) {
            log.debug("Command in sandbox {}: {}", id, e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The user that all programs in the containers run as. */
    String user() {
        return user;
    }

    private Path marker(UUID id) {
        return files.root(id).resolveSibling(id + ".ready");
    }

    static String name(UUID id) {
        return "rj-" + id;
    }
}
