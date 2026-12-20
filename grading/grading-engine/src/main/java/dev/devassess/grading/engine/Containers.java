package dev.devassess.grading.engine;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.exception.NotModifiedException;
import com.github.dockerjava.api.model.AccessMode;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.LogConfig;
import com.github.dockerjava.api.model.Ulimit;
import com.github.dockerjava.api.model.Volume;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Runs commands in short-lived containers with the same limits as the sandboxes (design 03 §14). */
public final class Containers implements AutoCloseable {

    /** On all our containers and networks, so that leftovers can be found after a crash. */
    private static final Map<String, String> LABEL = Map.of("rj.grader", "true");
    private static final long MB = 1024 * 1024;
    private static final int MAX_LOG = 1024 * 1024;

    /** @param mounts path in the container and what it shows; ends with :ro if it is read-only */
    record Command(String name, String image, int memoryMb, String network, List<Bind> mounts,
            List<String> environment, String shell) {
    }

    /** @param exitCode null if the time was over */
    record Finished(Integer exitCode, String log, long durationMs) {

        boolean ok() {
            return exitCode != null && exitCode == 0;
        }
    }

    private final DockerClient docker;
    private final String runtime;
    private final String user;

    /** @param runtime runsc (gVisor) or runc */
    public Containers(String runtime) {
        // Docker 29 refuses the very old API version that the library uses by default
        var config = DefaultDockerClientConfig.createDefaultConfigBuilder().withApiVersion("1.44").build();
        this.docker = DockerClientImpl.getInstance(config, new ZerodepDockerHttpClient.Builder()
                .dockerHost(config.getDockerHost()).sslConfig(config.getSSLConfig())
                .connectionTimeout(Duration.ofSeconds(5)).responseTimeout(Duration.ofMinutes(10)).build());
        this.runtime = runtime;
        try {
            int uid = (int) Files.getAttribute(Path.of("/proc/self"), "unix:uid");
            if (uid == 0) {
                throw new IllegalStateException("Grading cannot run as root yet (ADR-024)");
            }
            this.user = uid + ":" + Files.getAttribute(Path.of("/proc/self"), "unix:gid");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static Bind readOnly(Path path, String inContainer) {
        return new Bind(path.toAbsolutePath().toString(), new Volume(inContainer), AccessMode.ro);
    }

    static Bind writable(Path path, String inContainer) {
        return new Bind(path.toAbsolutePath().toString(), new Volume(inContainer), AccessMode.rw);
    }

    /** Runs a command to its end, or stops it when the time is over. The container is always removed. */
    Finished run(Command command, Duration limit) {
        long start = System.nanoTime();
        String id = start(command);
        try {
            Integer exit = waitFor(id, limit);
            if (exit == null) {
                kill(id);
            }
            return new Finished(exit, log(id), Duration.ofNanos(System.nanoTime() - start).toMillis());
        } finally {
            remove(id);
        }
    }

    String start(Command command) {
        String id = docker.createContainerCmd(command.image())
                .withName(command.name()).withLabels(LABEL).withUser(user).withWorkingDir("/workspace")
                .withEnv(command.environment()).withHostName("grader")
                .withCmd("sh", "-c", command.shell())
                .withHostConfig(HostConfig.newHostConfig()
                        .withRuntime(runtime).withNetworkMode(command.network())
                        .withNanoCPUs(2_000_000_000L)
                        .withMemory(command.memoryMb() * MB).withMemorySwap(command.memoryMb() * MB)
                        .withPidsLimit(512L).withUlimits(List.of(new Ulimit("nofile", 4096L, 4096L)))
                        .withCapDrop(Capability.ALL).withSecurityOpts(List.of("no-new-privileges"))
                        .withReadonlyRootfs(true)
                        .withTmpFs(Map.of("/tmp", "rw,nosuid,mode=1777,size=512m",
                                "/home/runner", "rw,nosuid,mode=1777,size=256m"))
                        // Endless output must not fill the disk of the host
                        .withLogConfig(new LogConfig(LogConfig.LoggingType.JSON_FILE,
                                Map.of("max-size", "10m", "max-file", "1")))
                        .withBinds(command.mounts()).withInit(true))
                .exec().getId();
        try {
            docker.startContainerCmd(id).exec();
        } catch (RuntimeException e) {
            remove(id);
            throw e;
        }
        return id;
    }

    /** @return null if it is still running when the time is over */
    Integer waitFor(String id, Duration limit) {
        try (var callback = docker.waitContainerCmd(id).start()) {
            return callback.awaitStatusCode(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (RuntimeException e) {
            if (isRunning(id)) {
                return null;   // the library reports "time is over" as an exception
            }
            Long code = docker.inspectContainerCmd(id).exec().getState().getExitCodeLong();
            return code == null ? -1 : code.intValue();
        }
    }

    boolean isRunning(String id) {
        return Boolean.TRUE.equals(docker.inspectContainerCmd(id).exec().getState().getRunning());
    }

    void kill(String id) {
        try {
            docker.killContainerCmd(id).exec();
        } catch (RuntimeException e) {
            if (isRunning(id)) {
                throw e;
            }
        }
    }

    /** The last megabyte of the output. Compilers and tests print what matters at the end. */
    String log(String id) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (var callback = new ResultCallback.Adapter<Frame>() {
            @Override
            public void onNext(Frame frame) {
                byte[] bytes = frame.getPayload();
                if (output.size() + bytes.length > 12 * MAX_LOG) {
                    return;
                }
                output.writeBytes(bytes);
            }
        }) {
            docker.logContainerCmd(id).withStdOut(true).withStdErr(true).exec(callback)
                    .awaitCompletion(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        String text = output.toString(StandardCharsets.UTF_8);
        return text.length() <= MAX_LOG ? text : "…" + text.substring(text.length() - MAX_LOG);
    }

    void remove(String id) {
        try {
            docker.removeContainerCmd(id).withForce(true).withRemoveVolumes(true).exec();
        } catch (NotFoundException | NotModifiedException e) {
            // already gone
        }
    }

    /** A network without a way out. Only the two containers of one job are in it. */
    void createNetwork(String name) {
        docker.createNetworkCmd().withName(name).withInternal(true).withLabels(LABEL).exec();
    }

    void removeNetwork(String name) {
        try {
            docker.removeNetworkCmd(name).exec();
        } catch (NotFoundException e) {
            // already gone
        }
    }

    /** @return the exact image behind a name, such as sha256:... */
    public String digest(String image) {
        return docker.inspectImageCmd(image).exec().getId();
    }

    /** After a crash of the worker, its containers may still run. Call it before the first job. */
    public void removeLeftovers() {
        docker.listContainersCmd().withShowAll(true).withLabelFilter(LABEL).exec()
                .forEach(container -> remove(container.getId()));
        docker.listNetworksCmd().withFilter("label", List.of("rj.grader=true")).exec()
                .forEach(network -> removeNetwork(network.getId()));
    }

    @Override
    public void close() {
        try {
            docker.close();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
