package dev.devassess.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.GradingCompletedV1;
import dev.devassess.platform.events.GradingFailedV1;
import dev.devassess.platform.events.GradingStartedV1;
import dev.devassess.platform.events.SessionExpiredV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.test.KafkaTestContainer;
import dev.devassess.platform.test.ServiceIntegrationTest;
import dev.devassess.platform.test.TestIdentityProvider;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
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

/** Real PostgreSQL, Kafka and Valkey. The test plays the three other services and the graders. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "SUBMISSION_CLIENT_SECRET=submission-secret")
@AutoConfigureRestTestClient
@Import(SubmissionsIT.Events.class)
class SubmissionsIT extends ServiceIntegrationTest implements KafkaTestContainer {

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> VALKEY = new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);

    static {
        VALKEY.start();
    }

    private static final UUID VERSION = UUID.fromString("01980000-0000-7000-9000-000000000001");
    private static final UUID CONTEST = UUID.fromString("01980000-0000-7000-9000-000000000002");
    private static final String SHA = "a".repeat(64);
    private static final List<String> REQUESTS = new CopyOnWriteArrayList<>();
    /** Answer of workspace-service: 200, 422 or 503. */
    private static volatile int snapshotStatus = 200;

    static class Events {

        final List<String> messages = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = {Topics.SUBMISSION_EVENTS, Topics.GRADING_JOBS}, groupId = "test")
        void on(String message) {
            messages.add(message);
        }
    }

    private final UUID user = UUID.randomUUID();
    private final UUID session = UUID.randomUUID();

    @Autowired
    private RestTestClient client;
    @Autowired
    private Events events;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;
    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) throws IOException {
        registry.add("devassess.issuer", TestIdentityProvider::issuer);
        TestIdentityProvider.handle("/oauth2/token", exchange -> answer(exchange, 200,
                "{\"access_token\": \"service-token\", \"token_type\": \"Bearer\", \"expires_in\": 600}"));
        HttpServer others = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        others.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        others.createContext("/", SubmissionsIT::otherServices);
        others.start();
        for (String service : List.of("challenge-service", "assessment-service", "workspace-service")) {
            registry.add("spring.cloud.discovery.client.simple.instances." + service + "[0].uri",
                    () -> "http://localhost:" + others.getAddress().getPort());
        }
    }

    private static void otherServices(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        REQUESTS.add(path + " " + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        if (!"Bearer service-token".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            answer(exchange, 401, "{}");
        } else if (path.endsWith("/submission-permits")) {
            answer(exchange, 200, "{\"challengeVersionId\": \"" + VERSION + "\", \"stackProfile\": \"java@1\", \"contestId\": \""
                    + CONTEST + "\"}");
        } else if (path.endsWith(":release")) {
            answer(exchange, 204, "");
        } else if (path.endsWith("/snapshots")) {
            answer(exchange, snapshotStatus, snapshotStatus == 200
                    ? "{\"key\": \"submissions/x.tar.zst\", \"sha256\": \"" + SHA + "\", \"bytes\": 5}"
                    : "{\"status\": " + snapshotStatus + ", \"title\": \"t\", \"detail\": \"big.bin is too large\", "
                            + "\"code\": \"" + (snapshotStatus == 422 ? "SUBMISSION_TOO_LARGE" : "X") + "\"}");
        } else {
            answer(exchange, 200, """
                    {"slug": "todo", "stackProfile": "java@1", "imageDigest": "sha256:1", "starterKey": "s",
                     "starterSha256": "%1$s", "editable": ["src/main/**"], "deny": [], "graderRevision": 2,
                     "grading": {"mode": "IN_PROCESS", "buildCommand": "b", "testCommand": "t", "reports": "target/r",
                       "timeoutSeconds": 60}, "hiddenTestsKey": "h", "hiddenTestsSha256": "%1$s",
                     "canaries": ["Canary#*"], "categories": {"validation": 80, "regression": 20},
                     "expectedTests": [
                       {"id": "ATest#visible", "visibility": "VISIBLE", "category": "regression", "weight": 1, "displayName": "Visible"},
                       {"id": "BTest#secretName", "visibility": "HIDDEN", "category": "validation", "weight": 3, "displayName": "Friendly name"},
                       {"id": "BTest#other", "visibility": "HIDDEN", "category": "validation", "weight": 1, "displayName": "Other"},
                       {"id": "Canary#fails", "visibility": "CANARY", "category": null, "weight": 0, "displayName": "Canary"}]}
                    """.formatted(SHA));
        }
    }

    @AfterEach
    void finishEverything() {
        snapshotStatus = 200;
        jdbc.sql("UPDATE submissions SET status = 'FAILED' WHERE session_id = ? "
                + "AND status IN ('SNAPSHOTTING','QUEUED','RUNNING')").param(session).update();
    }

    @Test
    void submissionIsGradedAndHiddenTestsStaySecret() throws Exception {
        UUID id = submit("MANUAL", UUID.randomUUID());
        assertThat(state(id)).isEqualTo("QUEUED");
        JsonNode job = event(id, "GradingJobRequested", 1).get("data");
        assertThat(job.at("/archive/key").asString()).isEqualTo("submissions/x.tar.zst");
        assertThat(job.at("/commands/mode").asString()).isEqualTo("IN_PROCESS");
        assertThat(job.get("graderRevision").asInt()).isEqualTo(2);
        assertThat(event(id, "SubmissionAccepted", 0).at("/data/kind").asString()).isEqualTo("MANUAL");
        assertThat(event(id, "SubmissionAccepted", 0).at("/data/contestId").asString()).isEqualTo(CONTEST.toString());
        assertThat(REQUESTS).anyMatch(r -> r.contains("/by-session/" + session + "/snapshots")
                && r.contains("\"freeze\":false") && r.contains("\"strict\":true"));

        CompletableFuture<HttpResponse<String>> stream = stream(id, user);
        result("GradingStarted", id, new GradingStartedV1(id, 1, "build", "host"));
        await().atMost(Duration.ofSeconds(30)).until(() -> state(id).equals("RUNNING"));
        result("GradingCompleted", id, completed(id, 1, List.of(
                new GradingCompletedV1.Test("ATest#visible", "PASSED", 5, null),
                new GradingCompletedV1.Test("BTest#secretName", "PASSED", 5, null),
                new GradingCompletedV1.Test("BTest#other", "FAILED", 5, "expected secret-value\0"),
                new GradingCompletedV1.Test("Canary#fails", "FAILED", 5, "must fail")), List.of()));

        // The stream ends by itself after the result
        String text = stream.get(40, java.util.concurrent.TimeUnit.SECONDS).body();
        assertThat(text).contains("event:status", "\"status\":\"RUNNING\"", "event:graded", "\"score\":80");

        String answer = get("/api/v1/submissions/" + id);
        JsonNode details = json.readTree(answer);
        assertThat(details.at("/submission/score").decimalValue()).isEqualByComparingTo("80");
        assertThat(event(id, "SubmissionGraded", 0).at("/data/contestId").asString()).isEqualTo(CONTEST.toString());
        assertThat(details.at("/categories/validation/score").decimalValue()).isEqualByComparingTo("60");
        assertThat(details.at("/categories/validation/max").decimalValue()).isEqualByComparingTo("80");
        assertThat(event(id, "SubmissionGraded", 0).at("/data/contestId").asString()).isEqualTo(CONTEST.toString());
        assertThat(details.get("tests").size()).isEqualTo(3);
        assertThat(details.get("ignoredFiles").get(0).asString()).isEqualTo("pom.xml");
        assertThat(answer).contains("Friendly name", "ATest#visible")
                .doesNotContain("secretName", "secret-value", "anary", "logs-key");
        assertThat(event(id, "SubmissionGraded", 0).at("/data/score").decimalValue()).isEqualByComparingTo("80");
        assertThat(event(id, "SubmissionGraded", 0).at("/data/contestId").asString()).isEqualTo(CONTEST.toString());
    }

    @Test
    void onlyTheFirstResultOfTheCurrentAttemptCounts() {
        UUID id = submit("MANUAL", UUID.randomUUID());
        result("GradingCompleted", id, completed(id, 2, List.of(), List.of()));   // an attempt that does not exist
        result("GradingCompleted", id, completed(id, 1, List.of(
                new GradingCompletedV1.Test("ATest#visible", "PASSED", 5, null)), List.of("Canary#fails")));
        result("GradingCompleted", id, completed(id, 1, List.of(), List.of()));
        UUID last = UUID.randomUUID();
        result("Unknown", last, new GradingFailedV1(last, 1, "x", "h"));   // types from the future are skipped

        await().atMost(Duration.ofSeconds(30)).until(() -> state(id).equals("GRADED"));
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(10)).until(() ->
                json.readTree(get("/api/v1/submissions/" + id)).at("/submission/score").asDouble() == 20.0);
        assertThat(json.readTree(get("/api/v1/submissions/" + id)).get("integrityWarning").asBoolean()).isTrue();
        assertThat(count(id, "SubmissionGraded")).isEqualTo(1);
    }

    @Test
    void sameKeyGivesOneSubmission() {
        UUID key = UUID.randomUUID();
        List<UUID> ids = IntStream.range(0, 6).parallel().mapToObj(i -> submit("MANUAL", key)).distinct().toList();

        assertThat(ids).hasSize(1);
        assertThat(json.readTree(get("/api/v1/sessions/" + session + "/submissions")).get("items").size()).isEqualTo(1);
        post("FINAL", key).expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REUSED");
        event(ids.getFirst(), "GradingJobRequested", 1);
        assertThat(count(ids.getFirst(), "GradingJobRequested")).isEqualTo(1);
    }

    @Test
    void theTimerSubmitsExactlyOnce() {
        SessionExpiredV1 expired = new SessionExpiredV1(session, user, "TIMED", VERSION, "java@1", Instant.now(), null);
        send(Topics.SESSION_EVENTS, session, "SessionExpired", session, expired);
        send(Topics.SESSION_EVENTS, session, "SessionExpired", session, expired);   // another event id
        await().atMost(Duration.ofSeconds(30)).until(() -> items().size() == 1
                && items().get(0).get("status").asString().equals("QUEUED"));
        post("FINAL", UUID.randomUUID()).expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("ALREADY_SUBMITTED");

        assertThat(items().get(0).get("kind").asString()).isEqualTo("FINAL");
        assertThat(items().get(0).get("source").asString()).isEqualTo("AUTO_EXPIRY");
        assertThat(items().size()).isEqualTo(1);
        assertThat(REQUESTS).anyMatch(r -> r.contains("/by-session/" + session + "/snapshots")
                && r.contains("\"freeze\":true") && r.contains("\"strict\":false"));
    }

    @Test
    void refusedFilesGiveThePermitBack() {
        snapshotStatus = 422;
        UUID key = UUID.randomUUID();
        for (int i = 0; i < 2; i++) {   // the same request fails in the same way
            post("FINAL", key).expectStatus().isEqualTo(422)
                    .expectBody().jsonPath("$.code").isEqualTo("SUBMISSION_REJECTED")
                    .jsonPath("$.detail").isEqualTo("big.bin is too large");
        }
        assertThat(REQUESTS.stream().filter(r -> r.startsWith("/internal/v1/sessions/" + session
                + "/submission-permits/" + key + ":release"))).hasSize(1);

        snapshotStatus = 200;
        assertThat(state(submit("FINAL", UUID.randomUUID()))).isEqualTo("QUEUED");
    }

    @Test
    void theReconcilerFinishesWhatARequestCouldNot() {
        snapshotStatus = 503;
        UUID key = UUID.randomUUID();
        post("MANUAL", key).expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.code").isEqualTo("SUBMISSION_DELAYED");
        UUID id = UUID.fromString(items().get(0).get("id").asString());
        assertThat(state(id)).isEqualTo("SNAPSHOTTING");

        snapshotStatus = 200;
        due(id);
        await().atMost(Duration.ofSeconds(20)).until(() -> state(id).equals("QUEUED"));
        assertThat(submit("MANUAL", key)).isEqualTo(id);
    }

    @Test
    void ourOwnFailuresAreTriedThreeTimes() {
        UUID id = submit("MANUAL", UUID.randomUUID());
        event(id, "GradingJobRequested", 1);
        result("GradingFailed", id, new GradingFailedV1(id, 1, "Docker is down", "host"));
        await().atMost(Duration.ofSeconds(30)).until(() -> attempt(id) == 2);
        due(id);
        event(id, "GradingJobRequested", 2);

        // The second grader starts and is never heard of again
        result("GradingStarted", id, new GradingStartedV1(id, 2, "tests", "host"));
        await().atMost(Duration.ofSeconds(30)).until(() -> state(id).equals("RUNNING"));
        due(id);
        await().atMost(Duration.ofSeconds(30)).until(() -> attempt(id) == 3);
        result("GradingCompleted", id, completed(id, 2, List.of(), List.of()));   // it was only slow: too late
        due(id);
        event(id, "GradingJobRequested", 3);
        assertThat(state(id)).isEqualTo("QUEUED");

        result("GradingFailed", id, new GradingFailedV1(id, 3, "Docker is down", "host"));
        await().atMost(Duration.ofSeconds(30)).until(() -> state(id).equals("FAILED"));
        event(id, "SubmissionFailed", 0);
    }

    @Test
    void waitingSubmissionsAreLimited() {
        for (int i = 0; i < 3; i++) {
            submit("MANUAL", UUID.randomUUID());
        }
        post("MANUAL", UUID.randomUUID()).expectStatus().isEqualTo(429);
    }

    @Test
    void administratorsSeeTheGradingQueue() {
        client.get().uri("/api/v1/admin/grading-queue").header("Authorization", bearer(UUID.randomUUID())).exchange()
                .expectStatus().isForbidden();
        String admin = "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE", "ADMIN");
        client.get().uri("/api/v1/admin/grading-queue").header("Authorization", admin).exchange()
                .expectStatus().isOk().expectBody().jsonPath("$.queued").isNumber()
                .jsonPath("$.running").isNumber().jsonPath("$.gradedLastHour").isNumber();
    }

    @Test
    void strangersSeeNothing() throws Exception {
        UUID id = submit("MANUAL", UUID.randomUUID());
        UUID stranger = UUID.randomUUID();
        client.get().uri("/api/v1/submissions/" + id).header("Authorization", bearer(stranger)).exchange()
                .expectStatus().isNotFound();
        client.get().uri("/api/v1/sessions/" + session + "/submissions").header("Authorization", bearer(stranger))
                .exchange().expectBody().jsonPath("$.items.length()").isEqualTo(0);
        assertThat(stream(id, stranger).get(10, java.util.concurrent.TimeUnit.SECONDS).statusCode()).isEqualTo(404);
        client.get().uri("/api/v1/submissions/" + id).exchange().expectStatus().isUnauthorized();
        client.post().uri("/api/v1/sessions/" + session + "/submissions").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).body("{\"kind\": \"MANUAL\"}").exchange()
                .expectStatus().isBadRequest();   // no Idempotency-Key
    }

    // ---- helpers

    private RestTestClient.ResponseSpec post(String kind, UUID key) {
        return client.post().uri("/api/v1/sessions/" + session + "/submissions").header("Authorization", bearer(user))
                .header("Idempotency-Key", key.toString()).contentType(MediaType.APPLICATION_JSON)
                .body("{\"kind\": \"" + kind + "\"}").exchange();
    }

    private UUID submit(String kind, UUID key) {
        return UUID.fromString(json.readTree(post(kind, key).expectStatus().isEqualTo(202)
                .expectBody(String.class).returnResult().getResponseBody()).get("id").asString());
    }

    private String get(String path) {
        return client.get().uri(path).header("Authorization", bearer(user)).exchange().expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
    }

    private JsonNode items() {
        return json.readTree(get("/api/v1/sessions/" + session + "/submissions")).get("items");
    }

    private String state(UUID id) {
        return json.readTree(get("/api/v1/submissions/" + id)).at("/submission/status").asString();
    }

    private int attempt(UUID id) {
        return jdbc.sql("SELECT current_attempt FROM submissions WHERE id = ?").param(id).query(Integer.class).single();
    }

    /** Instead of waiting for the pause. */
    private void due(UUID id) {
        jdbc.sql("UPDATE submissions SET next_attempt_at = now() WHERE id = ?").param(id).update();
    }

    private CompletableFuture<HttpResponse<String>> stream(UUID id, UUID reader) {
        return HttpClient.newHttpClient().sendAsync(HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/v1/submissions/" + id + "/events"))
                .header("Authorization", bearer(reader)).header("Accept", "text/event-stream").build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String bearer(UUID user) {
        return "Bearer " + TestIdentityProvider.token(user, "CANDIDATE");
    }

    private static GradingCompletedV1 completed(UUID id, int attempt, List<GradingCompletedV1.Test> tests,
            List<String> canariesPassed) {
        return new GradingCompletedV1(id, attempt, "COMPLETED", Map.of("build", 5L), tests, List.of("pom.xml"),
                canariesPassed, List.of(), List.of(), null, "logs-key", "host", "sha256:1", "test");
    }

    private void result(String type, UUID id, Record data) {
        send(Topics.GRADING_RESULTS, id, type, id, data);
    }

    private void send(String topic, UUID key, String type, UUID id, Record data) {
        kafka.send(topic, key.toString(), json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1,
                Instant.now(), "test", "x", id, data))).join();
    }

    private long count(UUID submission, String type) {
        return events.messages.stream().filter(m -> m.contains(submission.toString())
                && m.contains("\"" + type + "\"")).count();
    }

    /** @param attempt 0 for events without this number */
    private JsonNode event(UUID submission, String type, int attempt) {
        return await().atMost(Duration.ofSeconds(40)).until(() -> events.messages.stream().map(json::readTree)
                .filter(e -> e.get("type").asString().equals(type)
                        && e.at("/data/submissionId").asString().equals(submission.toString())
                        && (attempt == 0 || e.at("/data/attempt").asInt() == attempt))
                .findFirst().orElse(null), java.util.Objects::nonNull);
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        try (exchange) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", status < 400 ? "application/json"
                    : "application/problem+json");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
