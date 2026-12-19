package dev.devassess.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Starts a real server on a free port and sends real HTTP requests. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ExtendWith(OutputCaptureExtension.class)
class WebStarterTest {

    @Autowired
    private RestTestClient client;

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
        byte[] body = client.post().uri("/body").contentType(MediaType.APPLICATION_JSON).body("{\"name\":\" \"}")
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

        client.get().uri("/closed").header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01").exchange()
                .expectBody().jsonPath("$.traceId").isEqualTo(traceId);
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
        byte[] body = client.get().uri(path).exchange()
                .expectStatus().isEqualTo(status)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().returnResult().getResponseBody();
        return json.readTree(body);
    }
}
