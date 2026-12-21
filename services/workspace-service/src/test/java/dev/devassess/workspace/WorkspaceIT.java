package dev.devassess.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.SessionCompletedV1;
import dev.devassess.platform.events.SessionCreatedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.test.KafkaTestContainer;
import dev.devassess.platform.test.ServiceIntegrationTest;
import dev.devassess.platform.test.TestIdentityProvider;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real PostgreSQL and Kafka, and a fake node agent that remembers every request. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"devassess.agent-secret=" + WorkspaceIT.SECRET, "devassess.stream-url=ws://stream.test/v1/stream",
                "devassess.preview-url=http://{token}.preview.test/", "devassess.listen-first=0s"})
@AutoConfigureRestTestClient
@Import(WorkspaceIT.SandboxEvents.class)
class WorkspaceIT extends ServiceIntegrationTest implements KafkaTestContainer {

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> VALKEY = new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);

    static {
        VALKEY.start();
    }

    private static final String NEWEST = " ORDER BY state IN ('DESTROYING','DESTROYED','FAILED','LOST'),"
            + " state_changed_at DESC LIMIT 1";
    static final String SECRET = "a-secret-only-for-this-test";
    private static final List<String> AGENT_REQUESTS = new CopyOnWriteArrayList<>();
    private static volatile int createStatus;
    private static volatile int hydrateStatus;
    private static HttpServer agent;

    static class SandboxEvents {

        final List<String> messages = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = Topics.SANDBOX_EVENTS, groupId = "test")
        void on(String message) {
            messages.add(message);
        }
    }

    private final UUID user = UUID.randomUUID();

    @Autowired
    private RestTestClient client;
    @Autowired
    private SandboxEvents events;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;

    @DynamicPropertySource
    static void startAgent(DynamicPropertyRegistry registry) throws IOException {
        agent = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        agent.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        agent.createContext("/v1/sandboxes", WorkspaceIT::fakeAgent);
        agent.start();
    }

    @BeforeEach
    void oneEmptyHost() {
        jdbc.sql("UPDATE warm_pools SET target = 0").update();
        jdbc.sql("UPDATE sandboxes SET state = 'DESTROYED'").update();
        jdbc.sql("UPDATE nodes SET reserved_mb = 0").update();
        jdbc.sql("DELETE FROM nodes WHERE id <> 'host-1' AND id NOT IN (SELECT node_id FROM sandboxes"
                + " WHERE node_id IS NOT NULL)").update();
        jdbc.sql("UPDATE nodes SET state = 'DRAINING' WHERE id <> 'host-1'").update();
        hydrateStatus = 204;
        createStatus = 200;
        heartbeat("[]").expectStatus().isOk();
    }

    @Test
    void preparesASandboxAndRemovesItAfterTheSession() {
        UUID session = startSession();
        UUID sandbox = awaitReady(session);

        JsonNode ready = event(session, "SandboxReady");
        assertThat(ready.get("data").get("sandboxId").asString()).isEqualTo(sandbox.toString());
        assertThat(reserved()).isEqualTo(1536);
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("POST /v1/sandboxes {") && r.contains("sha256:image")
                        && r.contains(sandbox.toString()))
                .anyMatch(r -> r.startsWith("POST /v1/sandboxes/" + sandbox + "/hydrate") && r.contains("starter-key"));

        send(session, "SessionCompleted", new SessionCompletedV1(session, user));
        await().atMost(Duration.ofSeconds(40)).until(() -> state(session).equals("DESTROYED"));
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("DELETE /v1/sandboxes/" + sandbox));
        assertThat(reserved()).isZero();
    }

    @Test
    void passesFileRequestsOnForTheOwnerOnly() {
        UUID session = startSession();
        UUID sandbox = awaitReady(session);
        String base = "/api/v1/sessions/" + session;

        call(HttpMethod.GET, base + "/tree").expectStatus().isOk()
                .expectBody().jsonPath("$.entries[0].path").isEqualTo("pom.xml");
        call(HttpMethod.GET, base + "/files/src/A b.java").expectStatus().isOk()
                .expectHeader().valueEquals("ETag", "\"v1\"")
                .expectHeader().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .expectBody(String.class).isEqualTo("content of /v1/sandboxes/" + sandbox + "/files/src/A b.java");
        client.put().uri(base + "/files/a.txt").header("Authorization", bearer()).header("If-Match", "\"old\"")
                .contentType(MediaType.TEXT_PLAIN).body("new").exchange().expectStatus().isEqualTo(412)
                .expectBody().jsonPath("$.code").isEqualTo("FILE_CHANGED");
        client.put().uri(base + "/files/a.txt").header("Authorization", bearer()).header("If-Match", "\"v1\"")
                .contentType(MediaType.TEXT_PLAIN).body("new").exchange().expectStatus().isNoContent()
                .expectHeader().valueEquals("ETag", "\"v2\"");

        String stranger = "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE");
        for (String path : List.of("/workspace", "/tree", "/files/a.txt")) {
            client.get().uri(base + path).header("Authorization", stranger).exchange().expectStatus().isNotFound();
            client.get().uri(base + path).exchange().expectStatus().isUnauthorized();
        }
        client.delete().uri(base + "/files/a.txt").header("Authorization", stranger).exchange()
                .expectStatus().isNotFound();
        // The two ways to write ".." in an address
        for (String trick : List.of("/files/../../../etc/passwd", "/files/..%2F..%2Fetc%2Fpasswd")) {
            int status = client.get().uri(java.net.URI.create(address() + base + trick))
                    .header("Authorization", bearer()).exchange().returnResult(byte[].class).getStatus().value();
            assertThat(status).isIn(400, 404);
        }
        assertThat(AGENT_REQUESTS).noneMatch(r -> r.contains("passwd"));
    }

    @Test
    void ownerGetsAStreamTicketAndCanRunTheTests() {
        UUID session = startSession();
        UUID sandbox = awaitReady(session);
        String base = "/api/v1/sessions/" + session;

        JsonNode answer = json.readTree(call(HttpMethod.POST, base + "/stream-tickets").expectStatus().isCreated()
                .expectBody().returnResult().getResponseBody());
        assertThat(answer.get("url").asString()).isEqualTo("ws://stream.test/v1/stream");
        String key = "ws:ticket:" + answer.get("ticket").asString();
        JsonNode stored = json.readTree(redis.opsForValue().get(key));
        assertThat(stored.get("sandboxId").asString()).isEqualTo(sandbox.toString());
        assertThat(stored.get("userId").asString()).isEqualTo(user.toString());
        assertThat(stored.get("recorded").asBoolean()).isFalse();   // practice
        assertThat(redis.getExpire(key)).isBetween(1L, 30L);
        assertThat(redis.opsForHash().get("route:sbx:" + sandbox, "agentUrl"))
                .isEqualTo("http://localhost:" + agent.getAddress().getPort());

        JsonNode run = json.readTree(call(HttpMethod.POST, base + "/visible-tests:run")
                .expectStatus().isEqualTo(202).expectBody().returnResult().getResponseBody());
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("POST /v1/sandboxes/" + sandbox + "/visible-tests:run")
                && r.contains(run.get("runId").asString()) && r.contains("mvn test"));

        String stranger = "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE");
        for (String path : List.of("/stream-tickets", "/visible-tests:run")) {
            client.post().uri(base + path).header("Authorization", stranger).exchange().expectStatus().isNotFound();
        }

        send(session, "SessionCompleted", new SessionCompletedV1(session, user));
        await().atMost(Duration.ofSeconds(40)).until(() -> !redis.hasKey("route:sbx:" + sandbox));
        call(HttpMethod.POST, base + "/stream-tickets").expectStatus().isEqualTo(409);
    }

    @Test
    void submissionServiceCanStoreTheFiles() {
        UUID session = startSession();
        UUID sandbox = awaitReady(session);
        UUID submission = UUID.randomUUID();

        snapshot(session, submission, "workspace.snapshots").expectStatus().isOk()
                .expectBody().jsonPath("$.key").isEqualTo("submissions/x").jsonPath("$.bytes").isEqualTo(5);
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("POST /v1/sandboxes/" + sandbox + "/snapshots")
                && r.contains(submission.toString()) && r.contains("\"freeze\":true"));
        snapshot(session, submission, "workspace.read").expectStatus().isForbidden();
        snapshot(UUID.randomUUID(), submission, "workspace.snapshots").expectStatus().isNotFound();
        call(HttpMethod.POST, "/internal/v1/sandboxes/by-session/" + session + "/snapshots")
                .expectStatus().isForbidden();   // a user, not a service
    }

    @Test
    void theTutorCanReadFilesAndNothingElse() {
        UUID session = startSession();
        awaitReady(session);
        String files = "/internal/v1/sandboxes/by-session/" + session;

        asService(HttpMethod.GET, files + "/tree", "workspace.read").expectStatus().isOk()
                .expectBody().jsonPath("$.entries[0].path").isEqualTo("pom.xml");
        asService(HttpMethod.GET, files + "/file?path=src/My App.java", "workspace.read").expectStatus().isOk()
                .expectBody(String.class).value(text -> assertThat(text).endsWith("/files/src/My App.java"));

        asService(HttpMethod.GET, files + "/tree", "workspace.snapshots").expectStatus().isForbidden();
        call(HttpMethod.GET, files + "/file?path=pom.xml").expectStatus().isForbidden();   // a user, not a service
        asService(HttpMethod.PUT, files + "/file?path=pom.xml", "workspace.read").expectStatus().isEqualTo(405);
        asService(HttpMethod.GET, "/internal/v1/sandboxes/by-session/" + UUID.randomUUID() + "/tree",
                "workspace.read").expectStatus().isNotFound();
    }

    private RestTestClient.ResponseSpec asService(HttpMethod method, String path, String scope) {
        String token = TestIdentityProvider.token(UUID.randomUUID(), c -> c.claim("scope", scope));
        return client.method(method).uri(path).header("Authorization", "Bearer " + token).exchange();
    }

    private RestTestClient.ResponseSpec snapshot(UUID session, UUID submission, String scope) {
        String token = TestIdentityProvider.token(UUID.randomUUID(), c -> c.claim("scope", scope));
        return client.post().uri("/internal/v1/sandboxes/by-session/" + session + "/snapshots")
                .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .body("{\"requestId\": \"" + submission + "\", \"freeze\": true, \"strict\": true}").exchange();
    }

    @Test
    void secondSandboxWaitsUntilMemoryIsFree() {
        UUID first = startSession();
        awaitReady(first);
        UUID second = startSession();
        await().atMost(Duration.ofSeconds(40)).until(() -> state(second).equals("CREATING"));
        call(HttpMethod.GET, "/api/v1/sessions/" + second + "/tree").expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("WORKSPACE_NOT_READY");
        assertThat(reserved()).isEqualTo(1536);

        send(first, "SessionCompleted", new SessionCompletedV1(first, user));

        awaitReady(second);
        assertThat(reserved()).isEqualTo(1536);
    }

    @Test
    void sandboxWithoutAHostFailsAfterTwoMinutes() {
        awaitReady(startSession());
        UUID waiting = startSession();
        await().atMost(Duration.ofSeconds(40)).until(() -> state(waiting).equals("CREATING"));
        jdbc.sql("UPDATE sandboxes SET provisioning_since = now() - interval '3 minutes' WHERE session_id = :id")
                .param("id", waiting).update();

        assertThat(event(waiting, "SandboxFailed").get("data").get("reason").asString()).isEqualTo("NO_CAPACITY");
        assertThat(reserved()).isEqualTo(1536);   // only the first one
    }

    @Test
    void missingImageFailsAtOnceAndBusyAgentIsAskedAgain() {
        createStatus = 422;
        UUID broken = startSession();
        assertThat(event(broken, "SandboxFailed").get("data").get("reason").asString())
                .isEqualTo("IMAGE_NOT_AVAILABLE");
        assertThat(reserved()).isZero();

        createStatus = 500;
        UUID unlucky = startSession();
        await().atMost(Duration.ofSeconds(40)).until(() ->
                AGENT_REQUESTS.stream().filter(r -> r.contains("\"" + sandboxOf(unlucky) + "\"")).count() >= 2);
        createStatus = 200;
        awaitReady(unlucky);
    }

    @Test
    void sameEventTwiceGivesOneSandbox() {
        UUID session = UUID.randomUUID();
        EventEnvelope<?> event = envelope(session, "SessionCreated", created(session));
        send(session, event);
        send(session, event);
        awaitReady(session);

        assertThat(jdbc.sql("SELECT count(*) FROM sandboxes WHERE session_id = :id").param("id", session)
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void heartbeatFindsForgottenAndMissingContainers() {
        UUID session = startSession();
        UUID sandbox = awaitReady(session);
        UUID unknown = UUID.randomUUID();
        UUID brandNew = UUID.randomUUID();
        String old = Instant.now().minusSeconds(600).toString();

        heartbeat("""
                [{"id": "%s", "running": true, "createdAt": "%s"}, {"id": "%s", "running": true, "createdAt": "%s"},
                 {"id": "%s", "running": true, "createdAt": "%s"}]
                """.formatted(sandbox, old, unknown, old, brandNew, Instant.now()))
                .expectStatus().isOk().expectBody().json("{\"destroy\": [\"" + unknown + "\"]}");
        assertThat(state(session)).isEqualTo("READY");

        // After a restart of the computer, the container exists but does not run
        jdbc.sql("UPDATE sandboxes SET state_changed_at = now() - interval '1 minute' WHERE id = :id")
                .param("id", sandbox).update();
        long before = createRequests(sandbox);
        heartbeat("[{\"id\": \"" + sandbox + "\", \"running\": false, \"createdAt\": \"" + old + "\"}]")
                .expectStatus().isOk();
        await().atMost(Duration.ofSeconds(20)).until(() ->
                createRequests(sandbox) > before && state(session).equals("READY"));
        assertThat(reserved()).isEqualTo(1536);
    }

    @Test
    void idlePracticeIsSuspendedAndResumed() {
        UUID session = startSession();
        UUID first = awaitReady(session);
        String base = "/api/v1/sessions/" + session;
        // Somebody used it 19 minutes ago, and then 21 minutes ago
        report(first, 19 * 60, "manifest-1", Instant.now().minusSeconds(100));
        notActiveFor(first, "19 minutes");
        await().during(Duration.ofSeconds(12)).atMost(Duration.ofSeconds(15)).until(() -> state(session).equals("READY"));
        notActiveFor(first, "21 minutes");
        await().atMost(Duration.ofSeconds(40)).until(() -> state(session).equals("SUSPENDED"));
        assertThat(reserved()).isZero();
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("POST /v1/sandboxes/" + first + "/autosaves")
                && r.contains(session.toString())).anyMatch(r -> r.startsWith("DELETE /v1/sandboxes/" + first));
        JsonNode workspace = workspace(session);
        assertThat(workspace.get("state").asString()).isEqualTo("SUSPENDED");
        assertThat(workspace.get("savedAt").asString()).isNotEmpty();

        String stranger = "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE");
        for (String action : List.of(":resume", ":reset")) {
            client.post().uri(base + "/workspace" + action).header("Authorization", stranger).exchange()
                    .expectStatus().isNotFound();
        }
        call(HttpMethod.POST, base + "/workspace:resume").expectStatus().isEqualTo(202);
        call(HttpMethod.POST, base + "/workspace:resume").expectStatus().isEqualTo(202);   // clicked twice
        UUID second = awaitReady(session);
        assertThat(second).isNotEqualTo(first);
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("POST /v1/sandboxes/" + second + "/hydrate")
                && r.contains("\"manifestKey\":\"final-manifest\""));
        assertThat(reserved()).isEqualTo(1536);
    }

    @Test
    void timedSessionsAreNeverSuspended() {
        UUID session = startSession("TIMED");
        notActiveFor(awaitReady(session), "3 hours");
        await().during(Duration.ofSeconds(12)).atMost(Duration.ofSeconds(15)).until(() -> state(session).equals("READY"));
    }

    @Test
    void damagedAutosaveDoesNotEndAPracticeSession() {
        UUID session = startSession();
        UUID first = awaitReady(session);
        notActiveFor(first, "1 hour");
        await().atMost(Duration.ofSeconds(40)).until(() -> state(session).equals("SUSPENDED"));

        hydrateStatus = 422;
        call(HttpMethod.POST, "/api/v1/sessions/" + session + "/workspace:resume").expectStatus().isEqualTo(202);
        await().atMost(Duration.ofSeconds(40)).until(() -> state(session).equals("SUSPENDED")
                && "AUTOSAVE_DAMAGED".equals(workspace(session).path("failureReason").asString("")));
        assertThat(reserved()).isZero();
        assertThat(events.messages).noneMatch(m -> m.contains("SandboxFailed") && m.contains(session.toString()));

        hydrateStatus = 204;
        call(HttpMethod.POST, "/api/v1/sessions/" + session + "/workspace:reset").expectStatus().isEqualTo(202);
        UUID fresh = awaitReady(session);
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("POST /v1/sandboxes/" + fresh + "/hydrate")
                && r.contains("\"manifestKey\":null"));
    }

    @Test
    void resetBeginsWithTheStarterFiles() {
        UUID session = startSession();
        UUID first = awaitReady(session);
        report(first, 0, "manifest-1", Instant.now());
        assertThat(workspace(session).get("savedAt").isNull()).isFalse();

        call(HttpMethod.POST, "/api/v1/sessions/" + session + "/workspace:reset").expectStatus().isEqualTo(202);
        assertThat(workspace(session).get("sandboxId").asString()).isNotEqualTo(first.toString());
        UUID second = awaitReady(session);

        assertThat(second).isNotEqualTo(first);
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("DELETE /v1/sandboxes/" + first))
                .anyMatch(r -> r.startsWith("POST /v1/sandboxes/" + second + "/hydrate")
                        && r.contains("\"manifestKey\":null"));
        assertThat(reserved()).isEqualTo(1536);
    }

    @Test
    void lostHostMovesTheSessionsToAnotherHost() {
        UUID session = startSession("TIMED");
        UUID first = awaitReady(session);
        Instant savedAt = Instant.now().minusSeconds(20);
        report(first, 0, "manifest-7", savedAt);
        // host-1 falls silent. A second host is there
        jdbc.sql("UPDATE nodes SET last_heartbeat_at = now() - interval '50 seconds' WHERE id = 'host-1'").update();
        heartbeat("host-2", "[]").expectStatus().isOk();

        JsonNode lost = event(session, "SandboxLost").get("data");
        assertThat(Instant.parse(lost.get("lostAt").asString())).isBefore(Instant.now().minusSeconds(45));
        JsonNode restored = event(session, "SandboxRestored").get("data");
        assertThat(restored.get("downtimeSeconds").asLong()).isBetween(50L, 90L);
        UUID second = sandboxOf(session);
        assertThat(second).isNotEqualTo(first);
        assertThat(AGENT_REQUESTS).anyMatch(r -> r.startsWith("POST /v1/sandboxes/" + second + "/hydrate")
                && r.contains("manifest-7"));
        assertThat(reserved()).isZero();
        JsonNode workspace = workspace(session);
        assertThat(workspace.get("moving").asBoolean()).isFalse();
        assertThat(Instant.parse(workspace.get("movedSavedAt").asString()).toEpochMilli())
                .isEqualTo(savedAt.toEpochMilli());

        // The old host comes back with its old container. Its reports do not count, and it must clean up
        String old = Instant.now().minusSeconds(600).toString();
        heartbeat("host-1", "[{\"id\": \"" + first + "\", \"running\": true, \"createdAt\": \"" + old
                + "\", \"idleSeconds\": 0, \"manifestKey\": \"stale\", \"savedAt\": \"" + Instant.now() + "\"}]")
                .expectBody().json("{\"destroy\": [\"" + first + "\"]}");
        assertThat(jdbc.sql("SELECT last_manifest_key FROM sandboxes WHERE id = :id").param("id", second)
                .query(String.class).single()).isEqualTo("manifest-7");
    }

    @Test
    void warmSandboxIsUsedOnceAndMakesRoom() {
        UUID session = startSession();   // now the stack is known
        awaitReady(session);
        String admin = "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE", "ADMIN");
        client.put().uri("/api/v1/admin/warm-pools/java-spring-maven@1").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).body("{\"target\": 1}").exchange().expectStatus().isNoContent();
        send(session, "SessionCompleted", new SessionCompletedV1(session, user));
        await().atMost(Duration.ofSeconds(40)).until(() -> warm() != null);
        UUID warm = warm();
        assertThat(AGENT_REQUESTS).noneMatch(r -> r.startsWith("POST /v1/sandboxes/" + warm + "/hydrate"));

        long creates = AGENT_REQUESTS.stream().filter(r -> r.startsWith("POST /v1/sandboxes {")).count();
        UUID next = startSession();
        assertThat(awaitReady(next)).isEqualTo(warm);
        assertThat(AGENT_REQUESTS.stream().filter(r -> r.startsWith("POST /v1/sandboxes {")).count()).isEqualTo(creates);
        send(next, "SessionCompleted", new SessionCompletedV1(next, user));
        await().atMost(Duration.ofSeconds(40)).until(() -> warm() != null);
        assertThat(warm()).as("a sandbox is never used twice").isNotEqualTo(warm);

        // A session with another stack needs the memory
        UUID other = UUID.randomUUID();
        SessionCreatedV1 c = created(other);
        send(other, "SessionCreated", new SessionCreatedV1(other, user, "PRACTICE", c.challengeVersionId(), "other@1",
                "sha256:other", 1536, 2048, "starter-key", "0".repeat(64), "test",
                "todo", null, false));
        awaitReady(other);
        assertThat(reserved()).isEqualTo(1536);
    }

    @Test
    void previewsChangesAndStarterFiles() {
        UUID session = startSession();
        UUID sandbox = awaitReady(session);
        String base = "/api/v1/sessions/" + session;

        String url = json.readTree(post(base + "/previews", bearer(), "{\"port\": 8000}").expectStatus().isCreated()
                .expectBody().returnResult().getResponseBody()).get("url").asString();
        assertThat(url).matches("http://[0-9a-f]{32}\\.preview\\.test/");
        String key = "preview:" + url.substring(7, 39);
        assertThat(redis.opsForHash().entries(key)).containsEntry("sandboxId", sandbox.toString())
                .containsEntry("port", "8000").containsEntry("userId", user.toString());
        assertThat(redis.getExpire(key)).isPositive();
        assertThat(redis.hasKey("route:sbx:" + sandbox)).isTrue();
        post(base + "/previews", bearer(), "{\"port\": 80}").expectStatus().isBadRequest();
        post(base + "/previews", "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE"),
                "{\"port\": 8000}").expectStatus().isNotFound();

        call(HttpMethod.GET, base + "/changes").expectStatus().isOk().expectBody()
                .json("[{\"path\": \"a.txt\", \"change\": \"NEW\"}]");
        call(HttpMethod.GET, base + "/starter/src/A.java").expectStatus().isOk()
                .expectHeader().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .expectBody(String.class).isEqualTo("content of /v1/sandboxes/" + sandbox + "/starter/src/A.java");
    }

    @Test
    void operationsPageIsOnlyForAdministrators() {
        UUID session = startSession();
        UUID sandbox = awaitReady(session);
        String admin = "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE", "ADMIN");
        for (String path : List.of("/nodes", "/sandboxes", "/warm-pools")) {
            call(HttpMethod.GET, "/api/v1/admin" + path).expectStatus().isForbidden();
            client.get().uri("/api/v1/admin" + path).header("Authorization", admin).exchange().expectStatus().isOk();
        }
        call(HttpMethod.POST, "/api/v1/admin/sandboxes/" + sandbox + ":kill").expectStatus().isForbidden();
        assertThat(state(session)).isEqualTo("READY");
        client.get().uri("/api/v1/admin/sandboxes?state=READY").header("Authorization", admin).exchange()
                .expectBody().jsonPath("$[0].id").isEqualTo(sandbox.toString())
                .jsonPath("$[0].userId").doesNotExist();

        post("/api/v1/admin/sandboxes/" + sandbox + ":kill", admin, "").expectStatus().isEqualTo(202);
        assertThat(event(session, "SandboxFailed").get("data").get("reason").asString()).isEqualTo("ENDED_BY_ADMIN");
        await().atMost(Duration.ofSeconds(40)).until(() -> state(session).equals("DESTROYED"));
        post("/api/v1/admin/sandboxes/" + sandbox + ":kill", admin, "").expectStatus().isEqualTo(409);
    }

    private RestTestClient.ResponseSpec post(String path, String authorization, String body) {
        return client.post().uri(path).header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    private JsonNode workspace(UUID session) {
        return json.readTree(call(HttpMethod.GET, "/api/v1/sessions/" + session + "/workspace").expectStatus().isOk()
                .expectBody().returnResult().getResponseBody());
    }

    private void report(UUID sandbox, long idleSeconds, String manifest, Instant savedAt) {
        heartbeat("[{\"id\": \"" + sandbox + "\", \"running\": true, \"createdAt\": \"" + Instant.now()
                + "\", \"idleSeconds\": " + idleSeconds + ", \"manifestKey\": \"" + manifest + "\", \"savedAt\": \""
                + savedAt + "\"}]").expectStatus().isOk();
    }

    private void notActiveFor(UUID sandbox, String time) {
        heartbeat("[{\"id\": \"" + sandbox + "\", \"running\": true, \"createdAt\": \"" + Instant.now()
                + "\", \"idleSeconds\": 99999}]").expectStatus().isOk();
        jdbc.sql("UPDATE sandboxes SET last_activity_at = now() - cast(:time AS interval) WHERE id = :id")
                .param("time", time).param("id", sandbox).update();
    }

    private UUID warm() {
        return jdbc.sql("SELECT id FROM sandboxes WHERE state = 'WARM'").query(UUID.class).optional().orElse(null);
    }

    @Test
    void heartbeatNeedsTheSecret() {
        client.post().uri("/internal/v1/nodes/n/heartbeats").exchange().expectStatus().isUnauthorized();
        client.post().uri("/internal/v1/nodes/n/heartbeats").header("Authorization", bearer()).exchange()
                .expectStatus().isUnauthorized();
    }

    // ---- the fake agent

    private static void fakeAgent(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        AGENT_REQUESTS.add(method + " " + path + " " + body);
        if (!("Bearer " + SECRET).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            answer(exchange, 401, "application/json", "{}");
        } else if (method.equals("POST") && path.equals("/v1/sandboxes")) {
            answer(exchange, createStatus, createStatus == 200 ? "application/json" : "application/problem+json",
                    createStatus == 200 ? "{\"containerId\": \"c1\"}"
                            : "{\"status\": " + createStatus + ", \"title\": \"t\", \"detail\": \"d\", "
                                    + "\"code\": \"IMAGE_NOT_AVAILABLE\"}");
        } else if (path.endsWith("/hydrate") && hydrateStatus != 204) {
            answer(exchange, hydrateStatus, "application/problem+json", "{\"status\": " + hydrateStatus
                    + ", \"title\": \"t\", \"detail\": \"d\", \"code\": \"AUTOSAVE_DAMAGED\"}");
        } else if (path.endsWith("/autosaves")) {
            answer(exchange, 200, "application/json",
                    "{\"manifestKey\": \"final-manifest\", \"savedAt\": \"" + Instant.now() + "\"}");
        } else if (path.endsWith("/changes")) {
            answer(exchange, 200, "application/json", "[{\"path\": \"a.txt\", \"change\": \"NEW\"}]");
        } else if (path.endsWith("/snapshots")) {
            answer(exchange, 200, "application/json",
                    "{\"key\": \"submissions/x\", \"sha256\": \"" + "a".repeat(64) + "\", \"bytes\": 5}");
        } else if (path.endsWith("/tree")) {
            answer(exchange, 200, "application/json",
                    "{\"entries\": [{\"path\": \"pom.xml\", \"type\": \"file\", \"size\": 1}], \"truncated\": false}");
        } else if (method.equals("GET")) {
            exchange.getResponseHeaders().set("ETag", "\"v1\"");
            answer(exchange, 200, "text/html", "content of " + path);
        } else if (method.equals("PUT") && !"\"v1\"".equals(exchange.getRequestHeaders().getFirst("If-Match"))) {
            answer(exchange, 412, "application/problem+json",
                    "{\"status\": 412, \"title\": \"t\", \"detail\": \"d\", \"code\": \"FILE_CHANGED\"}");
        } else {
            exchange.getResponseHeaders().set("ETag", "\"v2\"");
            answer(exchange, 204, "application/json", "");
        }
    }

    private static void answer(HttpExchange exchange, int status, String type, String body) throws IOException {
        try (exchange) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", type);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    // ---- helpers

    @org.springframework.boot.test.web.server.LocalServerPort
    private int port;

    private String address() {
        return "http://localhost:" + port;
    }

    private RestTestClient.ResponseSpec heartbeat(String sandboxes) {
        return heartbeat("host-1", sandboxes);
    }

    private RestTestClient.ResponseSpec heartbeat(String node, String sandboxes) {
        return client.post().uri("/internal/v1/nodes/{node}/heartbeats", node).header("Authorization", "Bearer " + SECRET)
                .contentType(MediaType.APPLICATION_JSON).body("""
                        {"agentUrl": "http://localhost:%d", "zone": "z", "capacityMb": 2048, "usedMb": 1,
                         "sandboxes": %s}
                        """.formatted(agent.getAddress().getPort(), sandboxes)).exchange();
    }

    private String bearer() {
        return "Bearer " + TestIdentityProvider.token(user, "CANDIDATE");
    }

    private RestTestClient.ResponseSpec call(HttpMethod method, String path) {
        return client.method(method).uri(path).header("Authorization", bearer()).exchange();
    }

    private SessionCreatedV1 created(UUID session) {
        return created(session, "PRACTICE");
    }

    private SessionCreatedV1 created(UUID session, String mode) {
        return new SessionCreatedV1(session, user, mode, UUID.randomUUID(), "java-spring-maven@1",
                "sha256:image", 1536, 2048, "starter-key", "0".repeat(64), "mvn test",
                "todo", null, !mode.equals("PRACTICE"));
    }

    private UUID startSession() {
        return startSession("PRACTICE");
    }

    private UUID startSession(String mode) {
        UUID session = UUID.randomUUID();
        send(session, "SessionCreated", created(session, mode));
        return session;
    }

    private static EventEnvelope<?> envelope(UUID session, String type, Record data) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), "assessment-service", "session",
                session, data);
    }

    private void send(UUID session, String type, Record data) {
        send(session, envelope(session, type, data));
    }

    private void send(UUID session, EventEnvelope<?> event) {
        kafka.send(Topics.SESSION_EVENTS, session.toString(), json.writeValueAsString(event)).join();
    }

    private UUID awaitReady(UUID session) {
        await().atMost(Duration.ofSeconds(40)).until(() -> state(session).equals("READY"));
        return sandboxOf(session);
    }

    private String state(UUID session) {
        return jdbc.sql("SELECT state FROM sandboxes WHERE session_id = :id" + NEWEST).param("id", session)
                .query(String.class).optional().orElse("");
    }

    private UUID sandboxOf(UUID session) {
        return jdbc.sql("SELECT id FROM sandboxes WHERE session_id = :id" + NEWEST).param("id", session)
                .query(UUID.class).optional().orElse(null);
    }

    private int reserved() {
        return jdbc.sql("SELECT reserved_mb FROM nodes WHERE id = 'host-1'").query(Integer.class).single();
    }

    private static long createRequests(UUID sandbox) {
        return AGENT_REQUESTS.stream().filter(r -> r.startsWith("POST /v1/sandboxes {")
                && r.contains(sandbox.toString())).count();
    }

    private JsonNode event(UUID sessionId, String type) {
        return await().atMost(Duration.ofSeconds(40)).until(() -> events.messages.stream().map(json::readTree)
                .filter(e -> e.get("type").asString().equals(type)
                        && e.get("data").get("sessionId").asString().equals(sessionId.toString()))
                .findFirst().orElse(null), java.util.Objects::nonNull);
    }
}
