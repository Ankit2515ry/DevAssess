package dev.devassess.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.devassess.platform.test.TestIdentityProvider;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Starts a real server on a free port and sends real HTTP requests. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ExtendWith(OutputCaptureExtension.class)
class WebStarterTest {

    private static final UUID USER = UUID.randomUUID();
    private static final String BEARER = "Bearer " + TestIdentityProvider.token(USER, "CANDIDATE");

    @Autowired
    private RestTestClient client;

    @DynamicPropertySource
    static void identityProvider(DynamicPropertyRegistry registry) {
        TestIdentityProvider.register(registry);
    }

    private final JsonMapper json = new JsonMapper();

    @Test
    void unknownPathReturnsProblemDetails() {
        JsonNode problem = getProblem("/does-not-exist", 404);

        assertThat(problem.get("code").asString()).isEqualTo("NOT_FOUND");
        assertThat(problem.get("type").asString()).isEqualTo("https://docs.devassess.example/errors/not-found");
        assertThat(problem.get("instance").asString()).isEqualTo("/does-not-exist");
        assertThat(problem.get("traceId").asString()).matches("[0-9a-f]{32}");
    }

    @Test
    void apiExceptionKeepsItsStatusCodeAndText() {
        JsonNode problem = getProblem("/closed", 409);

        assertThat(problem.get("code").asString()).isEqualTo("SESSION_NOT_ACTIVE");
        assertThat(problem.get("title").asString()).isEqualTo("Session is not active");
        assertThat(problem.get("detail").asString()).isEqualTo("Session 42 is COMPLETED.");
    }

    @Test
    void unexpectedErrorIsLoggedButNotShown(CapturedOutput output) {
        JsonNode problem = getProblem("/broken", 500);

        assertThat(problem.get("code").asString()).isEqualTo("INTERNAL_ERROR");
        assertThat(problem.toString()).doesNotContain("secret", "IllegalStateException");
        assertThat(output).contains("secret database password");
    }

    @Test
    void invalidParameterNamesTheParameter() {
        JsonNode problem = getProblem("/limited?limit=101", 400);

        assertThat(problem.get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("limit");
    }

    @Test
    void parameterOfTheWrongTypeIsABadRequest() {
        assertThat(getProblem("/limited?limit=abc", 400).get("code").asString()).isEqualTo("BAD_REQUEST");
    }

    @Test
    void invalidBodyNamesTheField() {
        byte[] body = client.post().uri("/body").header("Authorization", BEARER).contentType(MediaType.APPLICATION_JSON).body("{\"name\":\" \"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().returnResult().getResponseBody();

        assertThat(json.readTree(body).at("/errors/0/field").asString()).isEqualTo("name");
    }

    @Test
    void errorFromAFilterIsAlsoProblemDetails() {
        JsonNode problem = getProblem("/filtered", 403);

        assertThat(problem.get("code").asString()).isEqualTo("FORBIDDEN");
        assertThat(problem.get("instance").asString()).isEqualTo("/filtered");
    }

    @Test
    void logLinesAreJsonWithTheTraceIdOfTheError(CapturedOutput output) {
        String traceId = getProblem("/closed", 409).get("traceId").asString();

        List<JsonNode> lines = output.getOut().lines()
                .filter(line -> line.contains("about to fail"))
                .map(json::readTree)
                .toList();
        assertThat(lines).anySatisfy(line -> assertThat(line.get("traceId").asString()).isEqualTo(traceId));
    }

    @Test
    void continuesTheTraceOfTheCaller() {
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";

        client.get().uri("/closed").header("Authorization", BEARER).header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01").exchange()
                .expectBody().jsonPath("$.traceId").isEqualTo(traceId);
    }

    @Test
    void tokenIdentifiesTheUser() {
        client.get().uri("/whoami").header("Authorization", BEARER).exchange()
                .expectStatus().isOk().expectBody(String.class).isEqualTo(USER.toString());
    }

    @Test
    void requestWithoutTokenIs401() {
        client.get().uri("/whoami").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.code").isEqualTo("UNAUTHORIZED");
    }

    static Stream<Arguments> badTokens() {
        Date past = Date.from(Instant.now().minusSeconds(3600));
        return Stream.of(
                Arguments.of("expired", TestIdentityProvider.token(USER, c -> c.expirationTime(past))),
                Arguments.of("for another application", TestIdentityProvider.token(USER, c -> c.audience("other"))),
                Arguments.of("from another issuer", TestIdentityProvider.token(USER, c -> c.issuer("http://evil"))),
                Arguments.of("not a token", "abc"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("badTokens")
    void badTokenIs401(String why, String token) {
        client.get().uri("/whoami").header("Authorization", "Bearer " + token).exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.code").isEqualTo("UNAUTHORIZED");
    }

    @Test
    void methodForAnotherRoleIs403() {
        assertThat(getProblem("/admin", 403).get("code").asString()).isEqualTo("FORBIDDEN");
        client.get().uri("/admin").header("Authorization", "Bearer " + TestIdentityProvider.token(USER, "ADMIN"))
                .exchange().expectStatus().isOk();
    }

    @Test
    void usersAndServicesHaveSeparateApis() {
        String service = "Bearer " + TestIdentityProvider.token(USER, c -> c.claim("scope", "thing.read"));
        assertStatus("/api/v1/thing", BEARER, 200);
        assertStatus("/internal/v1/thing", BEARER, 403);
        assertStatus("/api/v1/thing", service, 403);
        assertStatus("/internal/v1/thing", service, 200);
    }

    private void assertStatus(String path, String authorization, int status) {
        client.get().uri(path).header("Authorization", authorization).exchange().expectStatus().isEqualTo(status);
    }

    @Test
    void onlyHealthIsExposed() {
        client.get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
        getProblem("/actuator/env", 404);
        getProblem("/actuator/metrics", 404);
    }

    private JsonNode getProblem(String path, int status) {
        byte[] body = client.get().uri(path).header("Authorization", BEARER).exchange()
                .expectStatus().isEqualTo(status)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().returnResult().getResponseBody();
        return json.readTree(body);
    }
}
