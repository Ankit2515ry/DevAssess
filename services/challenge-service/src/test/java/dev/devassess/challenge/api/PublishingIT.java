package dev.devassess.challenge.api;

import static org.assertj.core.api.Assertions.assertThat;

import dev.devassess.platform.test.ServiceIntegrationTest;
import dev.devassess.platform.test.TestIdentityProvider;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What challenge-cli sends, and what submission-service gets. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.flyway.locations=classpath:db/migration,classpath:db/seed",
                "devassess.content.endpoint=http://localhost:1", "devassess.content.access-key=a",
                "devassess.content.secret-key=b"})
@AutoConfigureRestTestClient
class PublishingIT extends ServiceIntegrationTest {

    private static final String PUBLISH = "challenge.publish";
    private static final String READ = "challenge.read";

    @Autowired
    private RestTestClient client;
    @Autowired
    private JdbcClient jdbc;
    private final JsonMapper json = new JsonMapper();
    private final String slug = "race-" + UUID.randomUUID().toString().substring(0, 8);

    @BeforeEach
    void stackProfiles() {
        for (String id : new String[] {"java-spring-maven@1", "blackbox-junit@1"}) {
            send(HttpMethod.PUT, "/internal/v1/stack-profiles/" + id, PUBLISH, """
                    {"imageDigest": "sha256:%s", "reservationMb": 512, "limitMb": 1024, "visibleTestCommand": "x"}
                    """.formatted(id), 204);
        }
    }

    /** The other tests use the same database, and they know which challenges are in the catalog. */
    @AfterEach
    void hideFromTheCatalog() {
        jdbc.sql("UPDATE challenges SET status = 'RETIRED' WHERE slug = ?").param(slug).update();
    }

    @Test
    void aNewVersionAppearsInTheCatalogAfterPublishing() {
        JsonNode first = register("a", "1", 70, 200);
        assertThat(first.get("version").asInt()).isEqualTo(1);
        assertThat(first.get("status").asString()).isEqualTo("VALIDATED");
        send(HttpMethod.GET, "/internal/v1/challenges/" + slug + "/stacks/java-spring-maven@1", READ, null, 404);

        publish(first);

        JsonNode launch = send(HttpMethod.GET, "/internal/v1/challenges/" + slug + "/stacks/java-spring-maven@1",
                READ, null, 200);
        assertThat(launch.get("challengeVersionId")).isEqualTo(first.get("versionId"));
        assertThat(launch.get("imageDigest").asString()).isEqualTo("sha256:java-spring-maven@1");
        assertThat(launch.get("timeLimitMinutes").asInt()).isEqualTo(70);

        // A second version replaces the first one only when it is published
        JsonNode second = register("b", "1", 80, 200);
        assertThat(second.get("version").asInt()).isEqualTo(2);
        publish(second);
        assertThat(send(HttpMethod.GET, "/internal/v1/challenges/" + slug + "/stacks/java-spring-maven@1", READ,
                null, 200).get("timeLimitMinutes").asInt()).isEqualTo(80);

        // A contest asks for the current version once and keeps it
        JsonNode current = send(HttpMethod.GET, "/internal/v1/challenges/" + slug, READ, null, 200);
        assertThat(current.get("challengeVersionId")).isEqualTo(second.get("versionId"));
        assertThat(current.at("/stacks/0").asString()).isEqualTo("java-spring-maven@1");
        String pinned = "/internal/v1/challenge-versions/" + first.get("versionId").asString()
                + "/stacks/java-spring-maven@1";
        assertThat(send(HttpMethod.GET, pinned, READ, null, 200).get("timeLimitMinutes").asInt()).isEqualTo(70);
        send(HttpMethod.GET, pinned, PUBLISH, null, 403);
        send(HttpMethod.GET, "/internal/v1/challenge-versions/" + register("c", "1", 90, 200).get("versionId")
                .asString() + "/stacks/java-spring-maven@1", READ, null, 404);   // not published yet
    }

    @Test
    void sameContentIsNotRegisteredTwiceAndNewTestsAreANewRevision() {
        JsonNode first = register("a", "1", 60, 200);
        assertThat(first.get("changed").asBoolean()).isTrue();

        JsonNode again = register("a", "1", 60, 200);
        assertThat(again.get("changed").asBoolean()).isFalse();
        assertThat(again.get("versionId")).isEqualTo(first.get("versionId"));
        assertThat(again.get("graderRevision").asInt()).isEqualTo(1);

        JsonNode newTests = register("a", "2", 60, 200);
        assertThat(newTests.get("changed").asBoolean()).isTrue();
        assertThat(newTests.get("version").asInt()).isEqualTo(1);
        assertThat(newTests.get("graderRevision").asInt()).isEqualTo(2);

        JsonNode grading = send(HttpMethod.GET, "/internal/v1/challenge-versions/"
                + first.get("versionId").asString() + "/grading?stack=java-spring-maven@1", READ, null, 200);
        assertThat(grading.get("graderRevision").asInt()).isEqualTo(2);
        assertThat(grading.get("hiddenTestsSha256").asString()).isEqualTo("2".repeat(64));
        assertThat(grading.at("/grading/mode").asString()).isEqualTo("BLACK_BOX");
        assertThat(grading.get("runnerImageDigest").asString()).isEqualTo("sha256:blackbox-junit@1");
        assertThat(grading.at("/app/healthPath").asString()).isEqualTo("/health");
        assertThat(grading.at("/expectedTests/0/id").asString()).isEqualTo("ApiTest#works");
        assertThat(grading.at("/categories/all").asInt()).isEqualTo(100);
    }

    @Test
    void refusesWrongRequests() {
        String body = body("a", "1", 60);
        send(HttpMethod.POST, "/internal/v1/challenges/" + slug + "/versions", READ, body, 403);
        send(HttpMethod.POST, "/internal/v1/challenges/other/versions", PUBLISH, body, 422);
        send(HttpMethod.POST, "/internal/v1/challenges/" + slug + "/versions", PUBLISH,
                body.replace("blackbox-junit@1", "unknown@1"), 422);
        send(HttpMethod.POST, "/internal/v1/challenges/" + slug + "/versions", PUBLISH,
                body.replace("\"BLACK_BOX\", \"buildCommand\"", "\"MAGIC\", \"buildCommand\""), 422);
        send(HttpMethod.POST, "/internal/v1/challenge-versions/" + UUID.randomUUID() + ":publish", PUBLISH, null, 404);
        send(HttpMethod.GET, "/internal/v1/challenge-versions/" + UUID.randomUUID()
                + "/grading?stack=java-spring-maven@1", READ, null, 404);
        send(HttpMethod.PUT, "/internal/v1/stack-profiles/java-spring-maven@1", READ, """
                {"imageDigest": "x", "reservationMb": 512, "limitMb": 1024, "visibleTestCommand": "x"}""", 403);
    }

    private void publish(JsonNode version) {
        send(HttpMethod.POST, "/internal/v1/challenge-versions/" + version.get("versionId").asString() + ":publish",
                PUBLISH, null, 204);
    }

    private JsonNode register(String content, String hidden, int minutes, int status) {
        return send(HttpMethod.POST, "/internal/v1/challenges/" + slug + "/versions", PUBLISH,
                body(content, hidden, minutes), status);
    }

    private String body(String content, String hidden, int minutes) {
        return """
                {"contentHash": "%s", "sourceCommit": "%s", "ticketKey": "t", "manifest": {
                   "schemaVersion": 1, "slug": "%s", "title": "Race", "difficulty": "HARD", "tags": ["rest"],
                   "timeLimitMinutes": %d, "aiPolicy": "OFF",
                   "stacks": {"java-spring-maven@1": {"starterDir": "s", "referenceDir": "r",
                     "editable": ["src/main/**"], "deny": [], "grading": {"mode": "BLACK_BOX", "buildCommand": "b",
                     "startCommand": "run", "timeoutSeconds": 60}}},
                   "blackBox": {"suiteDir": "b", "runnerProfile": "blackbox-junit@1",
                     "app": {"port": 8080, "healthPath": "/health", "startTimeoutSeconds": 60}},
                   "scoring": {"categories": {"all": 100}, "rules": [{"match": "*", "category": "all", "weight": 1}],
                     "canaries": ["IntegrityCanaryTest#*"]}},
                 "stacks": [{"stackProfile": "java-spring-maven@1", "starterKey": "k", "starterSha256": "%s",
                   "gradingMode": "BLACK_BOX", "editable": ["src/main/**"], "deny": []}],
                 "grader": {"hiddenTestsKey": "h", "hiddenTestsSha256": "%s", "validationReportKey": "v",
                   "reason": "test", "expectedTests": {"java-spring-maven@1": [{"id": "ApiTest#works",
                     "visibility": "HIDDEN", "category": "all", "weight": 1, "displayName": "Works"}]}}}
                """.formatted(content.repeat(64), "0".repeat(40), slug, minutes, "c".repeat(64), hidden.repeat(64));
    }

    private JsonNode send(HttpMethod method, String path, String scope, String body, int status) {
        String token = TestIdentityProvider.token(UUID.randomUUID(), c -> c.claim("scope", scope));
        var request = client.method(method).uri(path).header("Authorization", "Bearer " + token);
        byte[] answer = (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).body(body))
                .exchange().expectStatus().isEqualTo(status).expectBody().returnResult().getResponseBody();
        return answer == null || answer.length == 0 ? null : json.readTree(answer);
    }
}
