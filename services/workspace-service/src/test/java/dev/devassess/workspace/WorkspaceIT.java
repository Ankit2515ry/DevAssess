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
        properties = {"devassess.agent-secret=" + WorkspaceIT.SECRET, "devassess.stream-url=ws://stream.test/v1/stream"})
@AutoConfigureRestTestClient
@Import(WorkspaceIT.SandboxEvents.class)
class WorkspaceIT extends ServiceIntegrationTest implements KafkaTestContainer {

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> VALKEY = new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);

    static {
        VALKEY.start();
    }

    static final String SECRET = "a-secret-only-for-this-test";
    private static final List<String> AGENT_REQUESTS = new CopyOnWriteArrayList<>();
    private static volatile int createStatus;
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
        jdbc.sql("UPDATE sandboxes SET state = 'DESTROYED'").update();
        jdbc.sql("UPDATE nodes SET reserved_mb = 0").update();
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
        return client.post().uri("/internal/v1/nodes/host-1/heartbeats").header("Authorization", "Bearer " + SECRET)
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
        return new SessionCreatedV1(session, user, "PRACTICE", UUID.randomUUID(), "java-spring-maven@1",
                "sha256:image", 1536, 2048, "starter-key", "0".repeat(64), "mvn test");
    }

    private UUID startSession() {
        UUID session = UUID.randomUUID();
        send(session, "SessionCreated", created(session));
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
        return jdbc.sql("SELECT state FROM sandboxes WHERE session_id = :id").param("id", session)
                .query(String.class).optional().orElse("");
    }

    private UUID sandboxOf(UUID session) {
        return jdbc.sql("SELECT id FROM sandboxes WHERE session_id = :id").param("id", session)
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
