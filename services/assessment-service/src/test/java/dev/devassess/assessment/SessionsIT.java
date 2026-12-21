package dev.devassess.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.devassess.assessment.app.SessionService;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.SandboxFailedV1;
import dev.devassess.platform.events.SandboxLostV1;
import dev.devassess.platform.events.SandboxReadyV1;
import dev.devassess.platform.events.SandboxRestoredV1;
import dev.devassess.platform.events.SubmissionAcceptedV1;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real PostgreSQL and Kafka. The test plays challenge-service, identity-service and workspace-service. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "ASSESSMENT_CLIENT_SECRET=assessment-secret")
@AutoConfigureRestTestClient
@Import(SessionsIT.SessionEvents.class)
class SessionsIT extends ServiceIntegrationTest implements KafkaTestContainer {

    private static final AtomicInteger TOKENS = new AtomicInteger();
    private static final String BODY = "{\"challengeSlug\": \"%s\", \"stackProfile\": \"java-spring-maven@1\"}";

    static class SessionEvents {

        final List<String> messages = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = Topics.SESSION_EVENTS, groupId = "test")
        void on(String message) {
            messages.add(message);
        }
    }

    private final UUID user = UUID.randomUUID();

    @Autowired
    private RestTestClient client;
    @Autowired
    private SessionEvents events;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private SessionService service;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) throws IOException {
        registry.add("devassess.issuer", TestIdentityProvider::issuer);
        TestIdentityProvider.handle("/oauth2/token", exchange -> {
            TOKENS.incrementAndGet();
            answer(exchange, 200, """
                    {"access_token": "service-token", "token_type": "Bearer", "expires_in": 600}
                    """);
        });
        HttpServer challengeService = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        challengeService.createContext("/internal/v1/challenges/", exchange -> {
            boolean known = exchange.getRequestURI().getPath().endsWith("/todo/stacks/java-spring-maven@1");
            boolean token = "Bearer service-token".equals(exchange.getRequestHeaders().getFirst("Authorization"));
            answer(exchange, !token ? 401 : known ? 200 : 404, !token || !known ? "{}" : """
                    {"challengeVersionId": "01980000-0000-7000-9000-000000000001", "timeLimitMinutes": 60,
                     "aiPolicy": "HINTS", "stackProfile": "java-spring-maven@1", "imageDigest": "sha256:1",
                     "reservationMb": 1536, "limitMb": 2048, "starterKey": "key", "starterSha256": "hash",
                     "visibleTestCommand": "mvn test"}
                    """);
        });
        challengeService.start();
        registry.add("spring.cloud.discovery.client.simple.instances.challenge-service[0].uri",
                () -> "http://localhost:" + challengeService.getAddress().getPort());
    }

    @Test
    void sessionBecomesActiveWhenTheSandboxIsReady() {
        UUID id = start();
        assertThat(get(id).get("status").asString()).isEqualTo("PROVISIONING");
        JsonNode created = event(id, "SessionCreated");
        assertThat(created.get("data").get("imageDigest").asString()).isEqualTo("sha256:1");
        assertThat(created.get("data").get("userId").asString()).isEqualTo(user.toString());

        EventEnvelope<?> ready = sandboxEvent("SandboxReady", id, new SandboxReadyV1(id, UUID.randomUUID()));
        send(id, ready);
        send(id, ready);   // Kafka can deliver an event twice

        awaitStatus(id, "ACTIVE");
        assertThat(get(id).get("startedAt").isNull()).isFalse();
        assertThat(get(id).get("deadlineAt").isNull()).isTrue();   // practice has no time limit
        event(id, "SessionActivated");

        call(HttpMethod.POST, "/api/v1/sessions/" + id + ":end").expectStatus().isNoContent();
        assertThat(get(id).get("status").asString()).isEqualTo("COMPLETED");
        event(id, "SessionCompleted");
        call(HttpMethod.POST, "/api/v1/sessions/" + id + ":end").expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("SESSION_NOT_ACTIVE");
        assertThat(events.messages.stream().filter(m -> m.contains(id.toString())
                && m.contains("SessionActivated"))).hasSize(1);
    }

    @Test
    void failedSandboxFailsTheSessionAndAllowsANewOne() {
        UUID id = start();
        post("todo").expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("SESSION_ALREADY_OPEN");

        send(id, sandboxEvent("SandboxFailed", id, new SandboxFailedV1(id, UUID.randomUUID(), "NO_CAPACITY")));

        awaitStatus(id, "FAILED");
        assertThat(get(id).get("failureReason").asString()).isEqualTo("NO_CAPACITY");
        assertThat(start()).isNotEqualTo(id);
    }

    @Test
    void sessionWithoutAnAnswerFailsAfterThreeMinutes() {
        UUID id = start();
        jdbc.sql("UPDATE sessions SET created_at = now() - interval '4 minutes' WHERE id = :id")
                .param("id", id).update();

        awaitStatus(id, "FAILED");
        assertThat(get(id).get("failureReason").asString()).isEqualTo("PROVISIONING_TIMEOUT");
        event(id, "SessionFailed");
    }

    @Test
    void parallelClicksCreateOneSession() {
        List<Integer> answers = IntStream.range(0, 8).parallel()
                .mapToObj(i -> post("todo").returnResult(String.class).getStatus().value()).toList();

        assertThat(answers).containsOnlyOnce(201).allMatch(status -> status == 201 || status == 409);
    }

    @Test
    void otherUsersSeeNothing() {
        UUID id = start();
        String stranger = "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE");

        client.get().uri("/api/v1/sessions/" + id).header("Authorization", stranger).exchange()
                .expectStatus().isNotFound();
        client.post().uri("/api/v1/sessions/" + id + ":end").header("Authorization", stranger).exchange()
                .expectStatus().isNotFound();
        client.get().uri("/api/v1/me/sessions").header("Authorization", stranger).exchange()
                .expectBody().jsonPath("$.items.length()").isEqualTo(0);
        client.get().uri("/api/v1/sessions/" + id).exchange().expectStatus().isUnauthorized();
        assertThat(json.readTree(call(HttpMethod.GET, "/api/v1/me/sessions").expectBody(String.class)
                .returnResult().getResponseBody()).get("items").size()).isEqualTo(1);
    }

    @Test
    void timedSessionExpiresExactlyOnceAndEndsWithItsSubmission() {
        UUID id = startTimed();
        JsonNode session = get(id);
        assertThat(Duration.between(Instant.parse(session.get("startedAt").asString()),
                Instant.parse(session.get("deadlineAt").asString()))).isEqualTo(Duration.ofHours(1));
        call(HttpMethod.POST, "/api/v1/sessions/" + id + ":end").expectStatus().isEqualTo(409);

        jdbc.sql("UPDATE sessions SET deadline_at = now() - interval '3 seconds' WHERE id = :id").param("id", id)
                .update();
        IntStream.range(0, 4).parallel().forEach(i -> service.expireSessions());
        assertThat(get(id).get("status").asString()).isEqualTo("ACTIVE");   // 10 seconds for the last save

        jdbc.sql("UPDATE sessions SET deadline_at = now() - interval '11 seconds' WHERE id = :id").param("id", id)
                .update();
        IntStream.range(0, 8).parallel().forEach(i -> service.expireSessions());   // like 8 instances
        assertThat(get(id).get("status").asString()).isEqualTo("EXPIRING");
        JsonNode expired = event(id, "SessionExpired");
        assertThat(expired.at("/data/stackProfile").asString()).isEqualTo("java-spring-maven@1");
        permit(id, UUID.randomUUID(), "FINAL").expectStatus().isEqualTo(409);   // too late for the button

        EventEnvelope<?> accepted = submissionEvent("SubmissionAccepted", id, new SubmissionAcceptedV1(
                UUID.randomUUID(), id, user, UUID.randomUUID(), "FINAL", "AUTO_EXPIRY", Instant.now(), null));
        send(Topics.SUBMISSION_EVENTS, id, accepted);
        send(Topics.SUBMISSION_EVENTS, id, accepted);
        awaitStatus(id, "COMPLETED");
        event(id, "SessionCompleted");
        assertThat(count(id, "SessionExpired")).isEqualTo(1);
        assertThat(count(id, "SessionCompleted")).isEqualTo(1);
    }

    @Test
    void lostWorkspaceStopsTheClockAndGivesTheTimeBack() {
        UUID id = startTimed();
        Instant deadline = Instant.parse(get(id).get("deadlineAt").asString());
        send(id, sandboxEvent("SandboxLost", id, new SandboxLostV1(id, UUID.randomUUID(), Instant.now().minusSeconds(30))));
        await().atMost(Duration.ofSeconds(20)).until(() -> get(id).get("clockStopped").asBoolean());

        // The old deadline passes while nobody can work
        jdbc.sql("UPDATE sessions SET deadline_at = now() - interval '20 seconds' WHERE id = :id").param("id", id).update();
        service.expireSessions();
        assertThat(get(id).get("status").asString()).isEqualTo("ACTIVE");
        jdbc.sql("UPDATE sessions SET deadline_at = :d WHERE id = :id").param("id", id)
                .param("d", deadline.atOffset(java.time.ZoneOffset.UTC)).update();

        EventEnvelope<?> restored = sandboxEvent("SandboxRestored", id,
                new SandboxRestoredV1(id, UUID.randomUUID(), 75));
        send(id, restored);
        send(id, restored);   // the same event twice gives the time only once
        await().atMost(Duration.ofSeconds(20)).until(() -> !get(id).get("clockStopped").asBoolean());
        await().during(Duration.ofSeconds(2)).until(() -> get(id).get("timeCreditSeconds").asInt() == 75);
        assertThat(Instant.parse(get(id).get("deadlineAt").asString())).isEqualTo(deadline.plusSeconds(75));
    }

    @Test
    void sessionThatCannotBeMovedStillEnds() {
        UUID id = startTimed();
        jdbc.sql("UPDATE sessions SET deadline_at = now() - interval '1 minute',"
                + " sandbox_lost_at = now() - interval '16 minutes' WHERE id = :id").param("id", id).update();
        service.expireSessions();
        awaitStatus(id, "EXPIRING");
    }

    @Test
    void onlyOnePermitForTheFinalSubmission() {
        UUID id = startTimed();
        UUID first = UUID.randomUUID();
        permit(id, first, "MANUAL").expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("WRONG_SUBMISSION_KIND");
        permit(id, first, "FINAL").expectStatus().isOk()
                .expectBody().jsonPath("$.stackProfile").isEqualTo("java-spring-maven@1");
        permit(id, first, "FINAL").expectStatus().isOk();   // the answer was lost, so it asks again
        permit(id, UUID.randomUUID(), "FINAL").expectStatus().isEqualTo(409);
        assertThat(get(id).get("status").asString()).isEqualTo("SUBMITTING");

        internal("/internal/v1/sessions/" + id + "/submission-permits/" + UUID.randomUUID() + ":release", "{}")
                .expectStatus().isNoContent();
        assertThat(get(id).get("status").asString()).isEqualTo("SUBMITTING");   // another permit changes nothing
        internal("/internal/v1/sessions/" + id + "/submission-permits/" + first + ":release", "{}")
                .expectStatus().isNoContent();
        assertThat(get(id).get("status").asString()).isEqualTo("ACTIVE");
    }

    @Test
    void practicePermitsManyManualSubmissions() {
        UUID id = start();
        permit(id, UUID.randomUUID(), "MANUAL").expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("SESSION_NOT_ACTIVE");
        send(id, sandboxEvent("SandboxReady", id, new SandboxReadyV1(id, UUID.randomUUID())));
        awaitStatus(id, "ACTIVE");
        permit(id, UUID.randomUUID(), "MANUAL").expectStatus().isOk();
        permit(id, UUID.randomUUID(), "MANUAL").expectStatus().isOk();
        permit(id, UUID.randomUUID(), "FINAL").expectStatus().isEqualTo(409);
        // Without the scope, or as a user, there is no permit
        client.post().uri("/internal/v1/sessions/" + id + "/submission-permits").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).body("{}").exchange().expectStatus().isForbidden();
    }

    @Test
    void theTutorGetsThePolicyOfASession() {
        UUID id = start();
        assertThat(get(id).get("aiPolicy").asString()).isEqualTo("HINTS");
        asService("/internal/v1/sessions/" + id, "assessment.read").expectStatus().isOk().expectBody()
                .jsonPath("$.userId").isEqualTo(user.toString()).jsonPath("$.mode").isEqualTo("PRACTICE")
                .jsonPath("$.aiPolicy").isEqualTo("HINTS").jsonPath("$.recorded").isEqualTo(false);
        asService("/internal/v1/sessions/" + id, "assessment.permits").expectStatus().isForbidden();
        asService("/internal/v1/sessions/" + UUID.randomUUID(), "assessment.read").expectStatus().isNotFound();
    }

    private RestTestClient.ResponseSpec asService(String path, String scope) {
        String token = TestIdentityProvider.token(UUID.randomUUID(), c -> c.claim("scope", scope));
        return client.get().uri(path).header("Authorization", "Bearer " + token).exchange();
    }

    @Test
    void sameKeyGivesTheSameSession() {
        UUID key = UUID.randomUUID();
        List<String> ids = IntStream.range(0, 6).parallel().mapToObj(i -> startWithKey(key, "PRACTICE")
                .expectStatus().isCreated().expectBody(String.class).returnResult().getResponseBody())
                .map(body -> json.readTree(body).get("id").asString()).distinct().toList();
        assertThat(ids).hasSize(1);
        startWithKey(key, "TIMED").expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void timedSessionsNeedTheRules() {
        client.post().uri("/api/v1/sessions").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"challengeSlug\": \"todo\", \"stackProfile\": \"java-spring-maven@1\", \"mode\": \"TIMED\"}")
                .exchange().expectStatus().isEqualTo(422).expectBody().jsonPath("$.code").isEqualTo("RULES_NOT_ACCEPTED");
        startWithKey(UUID.randomUUID(), "TIMED").expectStatus().isCreated().expectBody()
                .jsonPath("$.recorded").isEqualTo(true);
        startWithKey(UUID.randomUUID(), "PRACTICE").expectStatus().isEqualTo(409);   // one open session per challenge
    }

    private RestTestClient.ResponseSpec startWithKey(UUID key, String mode) {
        return client.post().uri("/api/v1/sessions").header("Authorization", bearer())
                .header("Idempotency-Key", key.toString()).contentType(MediaType.APPLICATION_JSON)
                .body("{\"challengeSlug\": \"todo\", \"stackProfile\": \"java-spring-maven@1\", \"mode\": \""
                        + mode + "\", \"rulesAccepted\": " + !mode.equals("PRACTICE") + "}").exchange();
    }

    private UUID startTimed() {
        UUID id = UUID.fromString(json.readTree(startWithKey(UUID.randomUUID(), "TIMED").expectStatus().isCreated()
                .expectBody(String.class).returnResult().getResponseBody()).get("id").asString());
        send(id, sandboxEvent("SandboxReady", id, new SandboxReadyV1(id, UUID.randomUUID())));
        awaitStatus(id, "ACTIVE");
        return id;
    }

    private RestTestClient.ResponseSpec permit(UUID session, UUID permit, String kind) {
        return internal("/internal/v1/sessions/" + session + "/submission-permits",
                "{\"permitId\": \"%s\", \"userId\": \"%s\", \"kind\": \"%s\"}".formatted(permit, user, kind));
    }

    private RestTestClient.ResponseSpec internal(String path, String body) {
        String token = TestIdentityProvider.token(UUID.randomUUID(), c -> c.claim("scope", "assessment.permits"));
        return client.post().uri(path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    private long count(UUID session, String type) {
        return events.messages.stream().filter(m -> m.contains(session.toString())
                && m.contains("\"" + type + "\"")).count();
    }

    private static EventEnvelope<?> submissionEvent(String type, UUID sessionId, Record data) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), "submission-service", "submission",
                sessionId, data);
    }

    @Test
    void wrongRequestsHaveClearErrors() {
        post("unknown").expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("CHALLENGE_NOT_FOUND");
        post("../../admin").expectStatus().isBadRequest();
        client.post().uri("/api/v1/sessions").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"challengeSlug\": \"todo\", \"stackProfile\": \"a@1\", \"mode\": \"CONTEST\"}")
                .exchange().expectStatus().isBadRequest()
                .expectBody().jsonPath("$.code").isEqualTo("MODE_NOT_AVAILABLE");
        start();
        assertThat(TOKENS.get()).isLessThanOrEqualTo(8);   // the service token is reused, not fetched per user
    }

    // ---- helpers

    private String bearer() {
        return "Bearer " + TestIdentityProvider.token(user, "CANDIDATE");
    }

    private RestTestClient.ResponseSpec post(String slug) {
        return client.post().uri("/api/v1/sessions").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).body(BODY.formatted(slug)).exchange();
    }

    private UUID start() {
        String body = post("todo").expectStatus().isCreated().expectBody(String.class)
                .returnResult().getResponseBody();
        return UUID.fromString(json.readTree(body).get("id").asString());
    }

    private RestTestClient.ResponseSpec call(HttpMethod method, String path) {
        return client.method(method).uri(path).header("Authorization", bearer()).exchange();
    }

    private JsonNode get(UUID id) {
        return json.readTree(call(HttpMethod.GET, "/api/v1/sessions/" + id).expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody());
    }

    private void awaitStatus(UUID id, String status) {
        await().atMost(Duration.ofSeconds(40)).until(() -> get(id).get("status").asString().equals(status));
    }

    private JsonNode event(UUID sessionId, String type) {
        return await().atMost(Duration.ofSeconds(40)).until(() -> events.messages.stream().map(json::readTree)
                .filter(e -> e.get("type").asString().equals(type)
                        && e.get("aggregateId").asString().equals(sessionId.toString()))
                .findFirst().orElse(null), java.util.Objects::nonNull);
    }

    private static EventEnvelope<?> sandboxEvent(String type, UUID sessionId, Record data) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), "workspace-service", "sandbox",
                sessionId, data);
    }

    private void send(UUID sessionId, EventEnvelope<?> event) {
        send(Topics.SANDBOX_EVENTS, sessionId, event);
    }

    private void send(String topic, UUID sessionId, EventEnvelope<?> event) {
        kafka.send(topic, sessionId.toString(), json.writeValueAsString(event)).join();
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        try (exchange) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
