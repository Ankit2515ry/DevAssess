package dev.devassess.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.devassess.assessment.app.ContestService;
import dev.devassess.platform.events.ContestFinalizedV1;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.SandboxReadyV1;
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

/** Contests from their creation to the final ranking. The test plays all other services. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "ASSESSMENT_CLIENT_SECRET=assessment-secret")
@AutoConfigureRestTestClient
@Import(ContestsIT.ContestEvents.class)
class ContestsIT extends ServiceIntegrationTest implements KafkaTestContainer {

    private static final String VERSION = "01980000-0000-7000-9000-00000000000a";

    static class ContestEvents {

        final List<String> messages = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = {Topics.CONTEST_EVENTS, Topics.SESSION_EVENTS}, groupId = "contests-test")
        void on(String message) {
            messages.add(message);
        }
    }

    private final UUID user = UUID.randomUUID();
    private final String slug = "cup-" + UUID.randomUUID();

    @Autowired
    private RestTestClient client;
    @Autowired
    private ContestEvents events;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private ContestService contests;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) throws IOException {
        registry.add("devassess.issuer", TestIdentityProvider::issuer);
        TestIdentityProvider.handle("/oauth2/token", exchange -> answer(exchange, 200, """
                {"access_token": "service-token", "token_type": "Bearer", "expires_in": 600}
                """));
        HttpServer challengeService = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        challengeService.createContext("/internal/v1/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            switch (path) {
                case "/internal/v1/challenges/todo" -> answer(exchange, 200, """
                        {"challengeVersionId": "%s", "slug": "todo", "title": "To-do API",
                         "timeLimitMinutes": 60, "stacks": ["java-spring-maven@1", "node-express@1"]}
                        """.formatted(VERSION));
                case "/internal/v1/challenges/shop" -> answer(exchange, 200, """
                        {"challengeVersionId": "01980000-0000-7000-9000-00000000000b", "slug": "shop",
                         "title": "Shop", "timeLimitMinutes": 60, "stacks": ["node-express@1"]}
                        """);
                case "/internal/v1/challenge-versions/" + VERSION + "/stacks/java-spring-maven@1" ->
                    answer(exchange, 200, """
                        {"challengeVersionId": "%s", "timeLimitMinutes": 60, "aiPolicy": "NONE",
                         "stackProfile": "java-spring-maven@1", "imageDigest": "sha256:1",
                         "reservationMb": 1536, "limitMb": 2048, "starterKey": "key", "starterSha256": "hash",
                         "visibleTestCommand": "mvn test"}
                        """.formatted(VERSION));
                default -> answer(exchange, 404, "{}");
            }
        });
        challengeService.start();
        registry.add("spring.cloud.discovery.client.simple.instances.challenge-service[0].uri",
                () -> "http://localhost:" + challengeService.getAddress().getPort());
    }

    @Test
    void contestRunsFromRegistrationToTheFinalRanking() {
        UUID contest = create(null);
        JsonNode scheduled = event(contest, "ContestScheduled");
        assertThat(scheduled.at("/data/problems/1/label").asString()).isEqualTo("B");
        assertThat(scheduled.at("/data/problems/0/points").asInt()).isEqualTo(100);

        // Before the start nobody sees the tasks, and nobody can work
        JsonNode before = body(call(user, HttpMethod.GET, "/api/v1/contests/" + slug, null), 200);
        assertThat(before.get("problems").isNull()).isTrue();
        assertThat(before.at("/contest/registered").asBoolean()).isFalse();
        problem(startSession(user, contest, "todo"), 403, "NOT_REGISTERED");
        for (int i = 0; i < 2; i++) {   // twice is the same as once
            assertThat(body(register(user), 200).at("/contest/participants").asInt()).isEqualTo(1);
        }
        event(contest, "RegistrationCreated");
        problem(startSession(user, contest, "todo"), 409, "CONTEST_NOT_RUNNING");

        moveTimes(contest, "starts_at = now() - interval '1 minute'");
        tick();
        event(contest, "ContestStarted");
        problem(register(UUID.randomUUID()), 409, "REGISTRATION_CLOSED");
        problem(startSession(user, contest, "other"), 404, "CHALLENGE_NOT_FOUND");
        UUID session = UUID.fromString(body(startSession(user, contest, "todo"), 201).get("id").asString());
        problem(startSession(user, contest, "todo"), 409, "SESSION_ALREADY_OPEN");
        assertThat(body(call(user, HttpMethod.GET, "/api/v1/contests/" + slug, null), 200)
                .at("/problems/0/openSessionId").asString()).isEqualTo(session.toString());

        // The contest ends before the hour of the challenge, so the session ends with it
        Instant end = Instant.now().plusSeconds(600);
        moveTimes(contest, "ends_at = '" + end + "', freeze_at = now() + interval '1 second'");
        send(Topics.SANDBOX_EVENTS, session, "SandboxReady", new SandboxReadyV1(session, UUID.randomUUID()));
        await().atMost(Duration.ofSeconds(40)).until(() -> session(session).get("status").asString()
                .equals("ACTIVE"));
        assertThat(Duration.between(Instant.parse(session(session).get("deadlineAt").asString()), end).abs())
                .isLessThan(Duration.ofMillis(1));
        assertThat(session(session).get("contestSlug").asString()).isEqualTo(slug);
        await().atMost(Duration.ofSeconds(20)).until(() -> status(contest).equals("FROZEN"));
        event(contest, "ContestFrozen");

        // Several submissions, and every one is counted once
        for (String kind : List.of("MANUAL", "MANUAL", "FINAL")) {
            assertThat(body(permit(session, kind), 200).get("contestId").asString()).isEqualTo(contest.toString());
        }
        problem(permit(session, "MANUAL"), 409, "SESSION_NOT_ACTIVE");

        moveTimes(contest, "ends_at = now() - interval '1 minute', freeze_at = NULL");
        tick();
        event(contest, "ContestEnded");
        tick();
        assertThat(count(contest, "ContestClosed")).isZero();   // a session is still open
        for (String kind : List.of("MANUAL", "MANUAL", "FINAL")) {
            send(Topics.SUBMISSION_EVENTS, session, "SubmissionAccepted", new SubmissionAcceptedV1(
                    UUID.randomUUID(), session, user, UUID.fromString(VERSION), kind, "USER", Instant.now(), contest));
        }
        JsonNode closed = event(contest, "ContestClosed");
        assertThat(closed.at("/data/acceptedSubmissions").asInt()).isEqualTo(3);

        send(Topics.LEADERBOARD_EVENTS, contest, "ContestFinalized", new ContestFinalizedV1(contest, 1));
        await().atMost(Duration.ofSeconds(40)).until(() -> status(contest).equals("FINALIZED"));
        for (String type : List.of("ContestStarted", "ContestFrozen", "ContestEnded", "ContestClosed")) {
            assertThat(count(contest, type)).as(type).isEqualTo(1);
        }
    }

    @Test
    void neverMoreParticipantsThanPlaces() {
        UUID contest = create(3);
        List<Integer> answers = IntStream.range(0, 12).parallel()
                .mapToObj(i -> register(UUID.randomUUID()).returnResult(String.class).getStatus().value()).toList();
        assertThat(answers.stream().filter(status -> status == 200)).hasSize(3);
        assertThat(answers.stream().filter(status -> status == 409)).hasSize(9);
        problem(register(user), 409, "CONTEST_FULL");
        assertThat(jdbc.sql("SELECT count(*) FROM contest_registrations WHERE contest_id = ?").param(contest)
                .query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    void aHangingSessionDoesNotStopTheRankingForever() {
        UUID contest = create(null);
        body(register(user), 200);
        moveTimes(contest, "starts_at = now() - interval '1 hour'");
        body(startSession(user, contest, "todo"), 201);
        moveTimes(contest, "freeze_at = NULL, ends_at = now() - interval '20 minutes'");
        tick();
        tick();
        assertThat(count(contest, "ContestClosed")).isZero();
        moveTimes(contest, "ends_at = now() - interval '31 minutes'");
        tick();
        event(contest, "ContestClosed");
    }

    @Test
    void onlyAdministratorsCreateAndCancel() {
        Instant start = Instant.now().plusSeconds(3600);
        String good = contest(start, start.plusSeconds(3600), null, null, "todo", "shop");
        problem(call(user, HttpMethod.POST, "/api/v1/admin/contests", good), 403, "FORBIDDEN");
        problem(asAdmin(HttpMethod.POST, "/api/v1/admin/contests",
                contest(start, start.minusSeconds(1), null, null, "todo")), 422, "INVALID_CONTEST");
        problem(asAdmin(HttpMethod.POST, "/api/v1/admin/contests",
                contest(Instant.now().minusSeconds(5), start, null, null, "todo")), 422, "INVALID_CONTEST");
        problem(asAdmin(HttpMethod.POST, "/api/v1/admin/contests",
                contest(start, start.plusSeconds(60), start.plusSeconds(60), null, "todo")), 422, "INVALID_CONTEST");
        problem(asAdmin(HttpMethod.POST, "/api/v1/admin/contests",
                contest(start, start.plusSeconds(60), null, null, "todo", "todo")), 422, "INVALID_CONTEST");
        problem(asAdmin(HttpMethod.POST, "/api/v1/admin/contests",
                contest(start, start.plusSeconds(60), null, null, "unknown")), 404, "CHALLENGE_NOT_FOUND");

        JsonNode created = body(asAdmin(HttpMethod.POST, "/api/v1/admin/contests", good), 201);
        assertThat(created.at("/problems/1/stacks/0").asString()).isEqualTo("node-express@1");
        problem(asAdmin(HttpMethod.POST, "/api/v1/admin/contests", good), 409, "CONTEST_EXISTS");

        String cancel = "/api/v1/admin/contests/" + slug + ":cancel";
        problem(call(user, HttpMethod.POST, cancel, null), 403, "FORBIDDEN");
        asAdmin(HttpMethod.POST, cancel, null).expectStatus().isNoContent();
        problem(asAdmin(HttpMethod.POST, cancel, null), 409, "CONTEST_STARTED");
        problem(register(user), 409, "REGISTRATION_CLOSED");
        event(UUID.fromString(created.at("/contest/id").asString()), "ContestCancelled");
        assertThat(body(call(user, HttpMethod.GET, "/api/v1/contests", null), 200).toString()).contains(slug);
    }

    @Test
    void theModeAndTheContestBelongTogether() {
        problem(call(user, HttpMethod.POST, "/api/v1/sessions", """
                {"challengeSlug": "todo", "stackProfile": "java-spring-maven@1", "mode": "CONTEST"}
                """), 400, "MODE_NOT_AVAILABLE");
        problem(call(user, HttpMethod.POST, "/api/v1/sessions", """
                {"challengeSlug": "todo", "stackProfile": "java-spring-maven@1", "mode": "TIMED",
                 "contestId": "%s"}""".formatted(UUID.randomUUID())), 400, "MODE_NOT_AVAILABLE");
        problem(startSession(user, UUID.randomUUID(), "todo"), 404, "CONTEST_NOT_FOUND");
    }

    // ---- helpers

    private UUID create(Integer places) {
        Instant start = Instant.now().plusSeconds(3600);
        return UUID.fromString(body(asAdmin(HttpMethod.POST, "/api/v1/admin/contests", contest(start,
                start.plusSeconds(3600), start.plusSeconds(1800), places, "todo", "shop")), 201)
                .at("/contest/id").asString());
    }

    private String contest(Instant start, Instant end, Instant freeze, Integer places, String... challenges) {
        return """
                {"slug": "%s", "title": "Cup", "startsAt": "%s", "endsAt": "%s", "freezeAt": %s,
                 "maxParticipants": %s, "problems": [%s]}""".formatted(slug, start, end,
                freeze == null ? null : "\"" + freeze + "\"", places,
                java.util.Arrays.stream(challenges).map(c -> "{\"challengeSlug\": \"" + c + "\", \"points\": 100}")
                        .collect(java.util.stream.Collectors.joining(", ")));
    }

    private void moveTimes(UUID contest, String change) {
        jdbc.sql("UPDATE contests SET " + change + " WHERE id = ?").param(contest).update();
    }

    /** Like eight instances of the service at the same moment. */
    private void tick() {
        IntStream.range(0, 8).parallel().forEach(i -> contests.followTheClock());
    }

    private String status(UUID contest) {
        return jdbc.sql("SELECT status FROM contests WHERE id = ?").param(contest).query(String.class).single();
    }

    private RestTestClient.ResponseSpec register(UUID who) {
        return call(who, HttpMethod.POST, "/api/v1/contests/" + slug + "/registrations", null);
    }

    private RestTestClient.ResponseSpec startSession(UUID who, UUID contest, String challenge) {
        return call(who, HttpMethod.POST, "/api/v1/sessions", """
                {"challengeSlug": "%s", "stackProfile": "java-spring-maven@1", "mode": "CONTEST",
                 "contestId": "%s", "rulesAccepted": true}""".formatted(challenge, contest));
    }

    private JsonNode session(UUID id) {
        return body(call(user, HttpMethod.GET, "/api/v1/sessions/" + id, null), 200);
    }

    private RestTestClient.ResponseSpec permit(UUID session, String kind) {
        return request(TestIdentityProvider.token(UUID.randomUUID(), c -> c.claim("scope", "assessment.permits")),
                HttpMethod.POST, "/internal/v1/sessions/" + session + "/submission-permits",
                "{\"permitId\": \"%s\", \"userId\": \"%s\", \"kind\": \"%s\"}"
                        .formatted(UUID.randomUUID(), user, kind));
    }

    private RestTestClient.ResponseSpec asAdmin(HttpMethod method, String path, String body) {
        return request(TestIdentityProvider.token(UUID.randomUUID(), "ADMIN"), method, path, body);
    }

    private RestTestClient.ResponseSpec call(UUID who, HttpMethod method, String path, String body) {
        return request(TestIdentityProvider.token(who, "CANDIDATE"), method, path, body);
    }

    private RestTestClient.ResponseSpec request(String token, HttpMethod method, String path, String body) {
        var request = client.method(method).uri(path).header("Authorization", "Bearer " + token);
        return body == null ? request.exchange()
                : request.contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    private JsonNode body(RestTestClient.ResponseSpec answer, int status) {
        return json.readTree(answer.expectStatus().isEqualTo(status).expectBody(String.class).returnResult()
                .getResponseBody());
    }

    private void problem(RestTestClient.ResponseSpec answer, int status, String code) {
        assertThat(body(answer, status).get("code").asString()).isEqualTo(code);
    }

    private JsonNode event(UUID id, String type) {
        return await().atMost(Duration.ofSeconds(40)).until(() -> events.messages.stream().map(json::readTree)
                .filter(e -> e.get("type").asString().equals(type)
                        && e.get("aggregateId").asString().equals(id.toString()))
                .findFirst().orElse(null), java.util.Objects::nonNull);
    }

    private long count(UUID id, String type) {
        return events.messages.stream().filter(m -> m.contains(id.toString()) && m.contains("\"" + type + "\""))
                .count();
    }

    private void send(String topic, UUID key, String type, Record data) {
        kafka.send(topic, key.toString(), json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1,
                Instant.now(), "test", "test", key, data))).join();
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
