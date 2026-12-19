package dev.devassess.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.SandboxFailedV1;
import dev.devassess.platform.events.SandboxReadyV1;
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
        kafka.send(Topics.SANDBOX_EVENTS, sessionId.toString(), json.writeValueAsString(event)).join();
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
