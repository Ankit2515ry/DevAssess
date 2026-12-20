package dev.devassess.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Frame;
import com.github.luben.zstd.ZstdInputStream;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** The agent with real containers and an S3 server. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"devassess.agent.secret=" + SandboxAgentIT.SECRET, "devassess.agent.node-id=agent-it",
                "devassess.agent.url=http://localhost:1", "devassess.agent.runtime=runc",
                "devassess.agent.capacity-mb=1024", "devassess.agent.heartbeat-interval=1s",
                "devassess.agent.autosave-interval=1s",
                "devassess.agent.s3.content-bucket=content",
                "devassess.agent.s3.workspaces-bucket=content", "devassess.agent.s3.access-key=a",
                "devassess.agent.s3.secret-key=b", "management.server.port=0"})
@AutoConfigureRestTestClient
@DisabledIf(value = "insideAContainer", disabledReason = "Docker mounts folders of the host. A folder inside "
        + "the Jenkins container is not one of them.")
class SandboxAgentIT {

    static final String SECRET = "a-secret-only-for-this-test";
    private static final String IMAGE = "postgres:18.7";   // any image with "sleep"; we have this one

    private static final GenericContainer<?> S3 = new GenericContainer<>("adobe/s3mock:5.2.3")
            .withExposedPorts(9090).waitingFor(Wait.forHttp("/favicon.ico").forPort(9090));
    private static final StringBuffer HEARTBEATS = new StringBuffer();
    private static volatile String heartbeatAnswer = "{\"destroy\": []}";
    private static HttpServer workspaceService;

    private final UUID id = UUID.randomUUID();
    private final UUID session = UUID.randomUUID();

    @Autowired
    private RestTestClient client;
    @Autowired
    private DockerClient docker;
    @Autowired
    private S3Client s3;
    @Autowired
    private WorkspaceFiles files;
    @Autowired
    private Sandboxes sandboxes;
    @Autowired
    private Autosaves autosaves;

    static boolean insideAContainer() {
        return Files.exists(Path.of("/.dockerenv"));
    }

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry registry) throws IOException {
        S3.start();
        workspaceService = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        workspaceService.createContext("/internal/v1/nodes/agent-it/heartbeats", exchange -> {
            try (exchange) {
                HEARTBEATS.append(exchange.getRequestHeaders().getFirst("Authorization"))
                        .append(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] answer = heartbeatAnswer.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, answer.length);
                exchange.getResponseBody().write(answer);
            }
        });
        workspaceService.start();
        registry.add("devassess.agent.workspace-service",
                () -> "http://localhost:" + workspaceService.getAddress().getPort());
        registry.add("devassess.agent.s3.endpoint", () -> "http://localhost:" + S3.getMappedPort(9090));
        registry.add("devassess.agent.data-dir", () -> {
            Path folder = Path.of("target/agent-it").toAbsolutePath();
            return folder.toString();
        });
    }

    @AfterEach
    void removeSandbox() throws IOException {
        heartbeatAnswer = "{\"destroy\": []}";
        sandboxes.destroy(id);
    }

    @AfterAll
    static void stop() {
        workspaceService.stop(0);
        S3.stop();
    }

    @Test
    void createsAWorkingAndLimitedSandbox() throws Exception {
        create(IMAGE).expectStatus().isOk();
        hydrate().expectStatus().isNoContent();

        // Both sides see the same files, and both can write
        assertThat(inContainer("cat README.md")).isEqualTo("hello");
        assertThat(inContainer("echo from-inside > note.txt && cat note.txt")).isEqualTo("from-inside\n");
        call("GET", "/files/note.txt").expectStatus().isOk()
                .expectHeader().valueMatches("ETag", "\"[0-9a-f]{64}\"")
                .expectBody(String.class).isEqualTo("from-inside\n");
        call("GET", "/tree").expectStatus().isOk()
                .expectBody().jsonPath("$.entries[*].path").value(paths ->
                        assertThat(paths.toString()).contains("README.md", "note.txt"));

        // The limits
        assertThat(inContainer("id -u")).isNotEqualTo("0\n");
        assertThat(inContainer("touch /usr/bin/x 2>&1; ls /sys/class/net; grep CapEff /proc/self/status"))
                .contains("Read-only file system", "CapEff:\t0000000000000000").doesNotContain("eth0");
        assertThat(inContainer("cat /sys/fs/cgroup/memory.max /sys/fs/cgroup/pids.max"))
                .isEqualTo(256L * 1024 * 1024 + "\n512\n");
    }

    @Test
    void repeatingARequestDoesNoHarm() throws Exception {
        create(IMAGE).expectStatus().isOk();
        hydrate().expectStatus().isNoContent();
        inContainer("echo my-work > README.md");
        docker.stopContainerCmd("rj-" + id).withTimeout(1).exec();   // as after a restart of the computer

        create(IMAGE).expectStatus().isOk();
        hydrate().expectStatus().isNoContent();

        assertThat(inContainer("cat README.md")).isEqualTo("my-work\n");
        destroy().expectStatus().isNoContent();
        destroy().expectStatus().isNoContent();
        assertThat(files.root(id)).doesNotExist();
        assertThat(sandboxes.list()).noneMatch(s -> s.id().equals(id));
    }

    @Test
    void linkToAFileOfTheHostIsRefused() throws Exception {
        create(IMAGE).expectStatus().isOk();
        inContainer("ln -s /etc/passwd stolen.txt && ln -s /etc folder");

        call("GET", "/files/stolen.txt").expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("NOT_A_FILE");
        call("GET", "/files/folder/passwd").expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("PATH_NOT_USABLE");
    }

    @Test
    void wrongInputsHaveClearErrors() throws Exception {
        create("placeholder").expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.code").isEqualTo("IMAGE_NOT_AVAILABLE");
        create(IMAGE).expectStatus().isOk();
        hydrate("missing", "0".repeat(64)).expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.code").isEqualTo("STARTER_NOT_FOUND");
        upload();
        hydrate("starter.tar.zst", "0".repeat(64)).expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.code").isEqualTo("STARTER_DAMAGED");
    }

    @Test
    void snapshotContainsTheFilesAndTheSandboxContinues() throws Exception {
        create(IMAGE).expectStatus().isOk();
        hydrate().expectStatus().isNoContent();
        inContainer("mkdir -p src/ä target && echo code > src/ä/A.java && chmod +x src/ä/A.java "
                + "&& echo x > target/x && ln -s /etc/passwd link");
        UUID request = UUID.randomUUID();

        String first = snapshot(request, false, true).expectStatus().isOk().expectBody(String.class)
                .returnResult().getResponseBody();
        assertThat(first).contains("submissions/" + request + ".tar.zst");
        Map<String, String> content = unpack(request);
        assertThat(content).containsOnlyKeys("README.md", "src/ä/A.java").containsEntry("src/ä/A.java", "code\n");
        assertThat(first).contains(WorkspaceFiles.sha256(stored(request)));

        // The candidate can go on, and the same request gives the same archive
        assertThat(inContainer("echo later > README.md && cat README.md")).isEqualTo("later\n");
        snapshot(request, false, true).expectStatus().isOk().expectBody(String.class).isEqualTo(first);
    }

    @Test
    void snapshotsAtTheSameTimeDoNotDisturbEachOther() throws Exception {
        create(IMAGE).expectStatus().isOk();
        hydrate().expectStatus().isNoContent();
        UUID repeated = UUID.randomUUID();
        List<UUID> requests = List.of(repeated, repeated, UUID.randomUUID(), UUID.randomUUID());

        List<String> answers = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (var threads = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            for (UUID request : requests) {
                threads.execute(() -> answers.add(snapshot(request, false, true).expectBody(String.class)
                        .returnResult().getResponseBody()));
            }
        }

        assertThat(answers).hasSize(4).allMatch(answer -> answer.contains("sha256"));
        assertThat(inContainer("echo still-works")).isEqualTo("still-works\n");
    }

    @Test
    void finalSnapshotFreezesTheWorkspace() throws Exception {
        create(IMAGE).expectStatus().isOk();
        hydrate().expectStatus().isNoContent();

        snapshot(UUID.randomUUID(), true, true).expectStatus().isOk();

        assertThat(docker.inspectContainerCmd("rj-" + id).exec().getState().getPaused()).isTrue();
        assertThat(sandboxes.list()).anyMatch(s -> s.id().equals(id) && s.running());
        client.put().uri("/v1/sandboxes/{id}/files/new.txt", id).header("Authorization", "Bearer " + SECRET)
                .body("x").exchange().expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("WORKSPACE_FROZEN");
        call("GET", "/files/README.md").expectStatus().isOk();
        sandboxes.resumeLeftovers();   // a restart of the agent does not end the freeze
        assertThat(docker.inspectContainerCmd("rj-" + id).exec().getState().getPaused()).isTrue();
        destroy().expectStatus().isNoContent();
        assertThat(sandboxes.list()).noneMatch(s -> s.id().equals(id));
    }

    @Test
    void tooLargeFilesAreRefusedOrLeftOut() throws Exception {
        create(IMAGE).expectStatus().isOk();
        hydrate().expectStatus().isNoContent();
        inContainer("head -c 6000000 /dev/zero > big.bin");

        snapshot(UUID.randomUUID(), true, true).expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.code").isEqualTo("SUBMISSION_TOO_LARGE")
                .jsonPath("$.detail").value(detail -> assertThat(detail.toString()).contains("big.bin"));
        assertThat(inContainer("echo still-works")).isEqualTo("still-works\n");   // not frozen after a failure
        call("DELETE", "/files/README.md").expectStatus().isEqualTo(428);

        UUID afterDeadline = UUID.randomUUID();
        snapshot(afterDeadline, true, false).expectStatus().isOk();
        assertThat(unpack(afterDeadline)).containsOnlyKeys("README.md");
    }

    @Test
    void sandboxThatWasPausedByACrashContinues() throws Exception {
        create(IMAGE).expectStatus().isOk();
        docker.pauseContainerCmd("rj-" + id).exec();
        sandboxes.resumeLeftovers();
        assertThat(inContainer("echo awake")).isEqualTo("awake\n");
    }

    @Test
    void autosavedWorkComesBackInANewSandbox() throws Exception {
        byte[] starter = Archives.archive(tar -> {
            Archives.file(tar, "README.md", "hello", 0644);
            Archives.file(tar, "old.txt", "delete me", 0644);
            Archives.file(tar, "run.sh", "echo hi", 0644);
            Archives.file(tar, "same/kept.txt", "kept", 0644);
            Archives.file(tar, "folder/inside.txt", "x", 0644);
        });
        upload();
        s3.putObject(b -> b.bucket("content").key("big-starter.tar.zst"), RequestBody.fromBytes(starter));
        String sha256 = WorkspaceFiles.sha256(starter);
        create(IMAGE).expectStatus().isOk();
        hydrate(id, "big-starter.tar.zst", sha256, null).expectStatus().isNoContent();
        Thread.sleep(2500);
        assertThat(autosaves.saved(id).manifestKey()).as("nothing changed yet").isNull();

        inContainer("echo mine > README.md && rm old.txt && chmod +x run.sh && mkdir -p src/ä && echo code > src/ä/A.java"
                + " && rm -r folder && echo now-a-file > folder && ln -s /etc/passwd link && head -c 6000000 /dev/zero > big");
        await().atMost(Duration.ofSeconds(20)).until(() -> autosaves.saved(id).manifestKey() != null);
        call("GET", "/changes").expectStatus().isOk().expectBody().json("""
                [{"path": "README.md", "change": "MODIFIED"}, {"path": "big", "change": "NEW"},
                 {"path": "folder", "change": "NEW"}, {"path": "folder/inside.txt", "change": "DELETED"},
                 {"path": "old.txt", "change": "DELETED"}, {"path": "src/ä/A.java", "change": "NEW"}]""");
        call("GET", "/starter/README.md").expectStatus().isOk().expectBody(String.class).isEqualTo("hello");
        call("GET", "/starter/src/new").expectStatus().isNotFound();

        // The last copy before a suspend. It also finds a change of this moment.
        inContainer("echo at-the-end > last.txt");
        String saved = client.post().uri("/v1/sandboxes/{id}/autosaves", id).header("Authorization", "Bearer " + SECRET)
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("sessionId", session)).exchange()
                .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertThat(docker.inspectContainerCmd("rj-" + id).exec().getState().getPaused()).isTrue();
        String manifest = autosaves.saved(id).manifestKey();
        assertThat(saved).contains(manifest);
        await().atMost(Duration.ofSeconds(10)).until(() -> HEARTBEATS.toString().contains(manifest));
        destroy().expectStatus().isNoContent();
        assertThat(files.all()).doesNotContain(id);

        UUID second = UUID.randomUUID();
        try {
            sandboxes.create(second, IMAGE, 256);
            hydrate(second, "big-starter.tar.zst", sha256, manifest).expectStatus().isNoContent();
            assertThat(files.tree(second).entries().stream().filter(e -> e.type().equals("file"))
                    .map(WorkspaceFiles.Entry::path))
                    .containsExactly("README.md", "folder", "last.txt", "run.sh", "same/kept.txt", "src/ä/A.java");
            assertThat(new String(files.read(second, "README.md").bytes(), StandardCharsets.UTF_8)).isEqualTo("mine\n");
            assertThat(files.tree(second).entries()).anyMatch(e -> e.path().equals("run.sh") && e.executable());
            // It still knows what the starter was
            assertThat(files.changes(second)).contains(new WorkspaceFiles.Difference("README.md", "MODIFIED"),
                    new WorkspaceFiles.Difference("old.txt", "DELETED"));
            assertThat(autosaves.save(second, session).manifestKey()).isEqualTo(manifest);
        } finally {
            sandboxes.destroy(second);
        }
    }

    @Test
    void manifestOfAnotherSessionIsRefused() throws Exception {
        create(IMAGE).expectStatus().isOk();
        hydrate().expectStatus().isNoContent();
        files.write(id, "a.txt", "a".getBytes(StandardCharsets.UTF_8), null);
        String manifest = autosaves.save(id, UUID.randomUUID()).manifestKey();
        destroy();
        create(IMAGE).expectStatus().isOk();
        hydrate(id, "starter.tar.zst", WorkspaceFiles.sha256(upload()), manifest).expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.code").isEqualTo("AUTOSAVE_DAMAGED");
    }

    @Test
    void needsTheSecret() {
        client.get().uri("/v1/sandboxes/{id}/tree", id).exchange().expectStatus().isUnauthorized();
        client.get().uri("/v1/sandboxes/{id}/tree", id).header("Authorization", "Bearer wrong").exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void heartbeatReportsSandboxesAndRemovesUnknownOnes() throws Exception {
        create(IMAGE).expectStatus().isOk();
        await().atMost(Duration.ofSeconds(15)).until(() -> HEARTBEATS.toString().contains(id.toString()));
        assertThat(HEARTBEATS.toString()).contains("Bearer " + SECRET, "\"capacityMb\":1024");

        heartbeatAnswer = "{\"destroy\": [\"" + id + "\"]}";
        await().atMost(Duration.ofSeconds(15)).until(() ->
                sandboxes.list().stream().noneMatch(s -> s.id().equals(id)));
    }

    // ---- helpers

    private RestTestClient.ResponseSpec create(String image) {
        return client.post().uri("/v1/sandboxes").header("Authorization", "Bearer " + SECRET)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("sandboxId", id, "image", image, "memoryMb", 256)).exchange();
    }

    private byte[] upload() throws IOException {
        byte[] archive = Archives.archive(tar -> Archives.file(tar, "README.md", "hello", 0644));
        if (s3.listBuckets().buckets().isEmpty()) {
            s3.createBucket(b -> b.bucket("content"));
        }
        s3.putObject(b -> b.bucket("content").key("starter.tar.zst"), RequestBody.fromBytes(archive));
        return archive;
    }

    private RestTestClient.ResponseSpec hydrate() throws IOException {
        return hydrate("starter.tar.zst", WorkspaceFiles.sha256(upload()));
    }

    private RestTestClient.ResponseSpec hydrate(String key, String sha256) {
        return hydrate(id, key, sha256, null);
    }

    private RestTestClient.ResponseSpec hydrate(UUID sandbox, String key, String sha256, String manifest) {
        Map<String, Object> body = new java.util.HashMap<>(Map.of("starterKey", key, "sha256", sha256,
                "sessionId", session));
        body.put("manifestKey", manifest);
        return client.post().uri("/v1/sandboxes/{id}/hydrate", sandbox).header("Authorization", "Bearer " + SECRET)
                .contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    private RestTestClient.ResponseSpec snapshot(UUID request, boolean freeze, boolean strict) {
        return client.post().uri("/v1/sandboxes/{id}/snapshots", id).header("Authorization", "Bearer " + SECRET)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("requestId", request, "freeze", freeze, "strict", strict)).exchange();
    }

    private byte[] stored(UUID request) {
        return s3.getObjectAsBytes(b -> b.bucket("content").key("submissions/" + request + ".tar.zst")).asByteArray();
    }

    private Map<String, String> unpack(UUID request) throws IOException {
        Map<String, String> files = new java.util.HashMap<>();
        try (var tar = new TarArchiveInputStream(new ZstdInputStream(new ByteArrayInputStream(stored(request))))) {
            for (var entry = tar.getNextEntry(); entry != null; entry = tar.getNextEntry()) {
                files.put(entry.getName(), new String(tar.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    private RestTestClient.ResponseSpec destroy() {
        return call("DELETE", "");
    }

    private RestTestClient.ResponseSpec call(String method, String path) {
        return client.method(org.springframework.http.HttpMethod.valueOf(method))
                .uri("/v1/sandboxes/" + id + path).header("Authorization", "Bearer " + SECRET).exchange();
    }

    private String inContainer(String command) throws Exception {
        String exec = docker.execCreateCmd("rj-" + id).withAttachStdout(true).withAttachStderr(true)
                .withCmd("sh", "-c", command).exec().getId();
        var output = new ByteArrayOutputStream();
        docker.execStartCmd(exec).exec(new ResultCallback.Adapter<Frame>() {
            @Override
            public void onNext(Frame frame) {
                output.writeBytes(frame.getPayload());
            }
        }).awaitCompletion(20, TimeUnit.SECONDS);
        return output.toString(StandardCharsets.UTF_8);
    }
}
