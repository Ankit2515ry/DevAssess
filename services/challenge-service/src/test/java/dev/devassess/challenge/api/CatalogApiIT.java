package dev.devassess.challenge.api;

import static org.assertj.core.api.Assertions.assertThat;

import dev.devassess.platform.test.ServiceIntegrationTest;
import dev.devassess.platform.test.TestIdentityProvider;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** HTTP requests against the whole service, with the example challenges and a real PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.flyway.locations=classpath:db/migration,classpath:db/seed",
                "devassess.web.public-paths=/v3/api-docs/**,/swagger-ui/**",
                "devassess.content.bucket=content", "devassess.content.access-key=a",
                "devassess.content.secret-key=b"})
@AutoConfigureRestTestClient
class CatalogApiIT extends ServiceIntegrationTest {

    private static final GenericContainer<?> S3 = new GenericContainer<>("adobe/s3mock:5.2.3")
            .withExposedPorts(9090).waitingFor(Wait.forHttp("/favicon.ico").forPort(9090));

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        S3.start();
        registry.add("devassess.content.endpoint", () -> "http://localhost:" + S3.getMappedPort(9090));
    }

    @Autowired
    private S3Client s3;

    private static final String BEARER =
            "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE");
    private static final String PATH = "/api/v1/challenges";
    private static final List<String> NEWEST_FIRST = List.of("url-shortener", "ticket-booking-race", "rate-limiter",
            "payment-idempotency", "library-loans", "orders-n-plus-one", "todo-api-validation");

    @Autowired
    private RestTestClient client;

    private final JsonMapper json = new JsonMapper();

    @Test
    void listsOnlyPublishedChallengesNewestFirst() {
        JsonNode page = get(PATH, 200);

        assertThat(slugs(page)).isEqualTo(NEWEST_FIRST);   // no draft, no retired one
        assertThat(page.get("nextCursor").isNull()).isTrue();
        assertThat(page.at("/items/0")).isEqualTo(json.readTree("""
                {"slug": "url-shortener", "title": "Build a URL shortener", "difficulty": "EASY",
                 "tags": ["rest", "database"], "stacks": ["java-spring-maven", "node-express", "python-django"],
                 "timeLimitMinutes": 60}
                """));
    }

    @ParameterizedTest
    @CsvSource({"1", "2", "3", "7", "100"})
    void followingTheCursorVisitsEveryChallengeOnce(int limit) {
        assertThat(walk("?limit=" + limit, limit)).isEqualTo(NEWEST_FIRST);
    }

    @Test
    void filtersAlsoWorkAcrossPages() {
        assertThat(walk("?stack=java-spring-maven&limit=2", 2)).containsExactly("url-shortener",
                "ticket-booking-race", "payment-idempotency", "orders-n-plus-one", "todo-api-validation");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "difficulty=HARD                          | ticket-booking-race,payment-idempotency",
            "tag=database                             | url-shortener,ticket-booking-race,library-loans",
            "tag=data                                 | ''",
            "stack=python-django&difficulty=EASY&tag=rest | url-shortener,library-loans",
            "stack=cobol                              | ''"})
    void filters(String query, String expected) {
        List<String> slugs = expected.isEmpty() ? List.of() : List.of(expected.split(","));

        assertThat(slugs(get(PATH + "?" + query, 200))).isEqualTo(slugs);
    }

    @ParameterizedTest
    @CsvSource({"cursor=broken, INVALID_CURSOR", "limit=0, VALIDATION_FAILED", "limit=101, VALIDATION_FAILED",
            "limit=abc, BAD_REQUEST", "difficulty=IMPOSSIBLE, BAD_REQUEST"})
    void badInputIsAProblem(String query, String code) {
        assertThat(get(PATH + "?" + query, 400).get("code").asString()).isEqualTo(code);
    }

    @Test
    void showsOneChallenge() {
        JsonNode challenge = get(PATH + "/payment-idempotency", 200);

        assertThat(challenge.get("version").asInt()).isEqualTo(1);
        assertThat(challenge.get("timeLimitMinutes").asInt()).isEqualTo(120);
        assertThat(challenge.get("aiPolicy").asString()).isEqualTo("OFF");
        assertThat(challenge.at("/stacks/0/profile").asString()).isEqualTo("java-spring-maven@1");
        assertThat(challenge.at("/stacks/0/editable/0").asString()).isEqualTo("src/**");
    }

    @ParameterizedTest
    @CsvSource({"no-such-challenge", "draft-search-api", "retired-csv-import"})
    void unpublishedChallengesLookLikeUnknownOnes(String slug) {
        assertThat(get(PATH + "/" + slug, 404).get("code").asString()).isEqualTo("CHALLENGE_NOT_FOUND");
    }

    @Test
    void showsTheTicketOfAPublishedVersion() {
        s3.createBucket(b -> b.bucket("content"));
        s3.putObject(b -> b.bucket("content").key("challenges/todo-api-validation/v1/ticket.md"),
                RequestBody.fromString("# Tïcket"));

        client.get().uri(PATH + "/todo-api-validation/versions/1/ticket").header("Authorization", BEARER).exchange()
                .expectStatus().isOk()
                .expectHeader().contentType(MediaType.parseMediaType("text/markdown;charset=UTF-8"))
                .expectBody(byte[].class).value(b -> assertThat(new String(b, StandardCharsets.UTF_8))
                        .isEqualTo("# Tïcket"));
        UUID version = UUID.fromString(json.readTree(
                internal("/internal/v1/challenges/todo-api-validation/stacks/java-spring-maven@1", "challenge.read")
                        .expectBody(String.class).returnResult().getResponseBody()).get("challengeVersionId").asString());
        String internalPath = "/internal/v1/challenge-versions/" + version + "/ticket";
        internal(internalPath, "challenge.read").expectStatus().isOk().expectBody().jsonPath("$.text").isNotEmpty();
        internal(internalPath, "workspace.read").expectStatus().isForbidden();
        assertThat(get(PATH + "/url-shortener/versions/1/ticket", 404).get("code").asString())
                .isEqualTo("TICKET_NOT_FOUND");
        for (String hidden : List.of("/todo-api-validation/versions/2", "/draft-search-api/versions/1")) {
            assertThat(get(PATH + hidden + "/ticket", 404).get("code").asString()).isEqualTo("CHALLENGE_NOT_FOUND");
        }
    }

    @Test
    void servicesWithTheRightScopeGetTheLaunchSpec() {
        String path = "/internal/v1/challenges/todo-api-validation/stacks/java-spring-maven@1";
        internal(path, "challenge.read").expectStatus().isOk()
                .expectBody().jsonPath("$.timeLimitMinutes").isEqualTo(60)
                .jsonPath("$.stackProfile").isEqualTo("java-spring-maven@1")
                .jsonPath("$.imageDigest").exists()
                .jsonPath("$.visibleTestCommand").isEqualTo("mvn -o -q test");
        internal(path, "other.read").expectStatus().isForbidden();
        client.get().uri(path).header("Authorization", BEARER).exchange().expectStatus().isForbidden();
        internal("/internal/v1/challenges/draft-search-api/stacks/java-spring-maven@1", "challenge.read")
                .expectStatus().isNotFound();
        internal("/internal/v1/challenges/todo-api-validation/stacks/node-express@1", "challenge.read")
                .expectStatus().isNotFound();
    }

    private RestTestClient.ResponseSpec internal(String path, String scope) {
        String token = TestIdentityProvider.token(UUID.randomUUID(), c -> c.claim("scope", scope));
        return client.get().uri(path).header("Authorization", "Bearer " + token).exchange();
    }

    @Test
    void needsASignedInUser() {
        client.get().uri(PATH).exchange().expectStatus().isUnauthorized();
    }

    @Test
    void describesTheApi() {
        assertThat(get("/v3/api-docs", 200).get("paths").propertyNames()).contains(PATH, PATH + "/{slug}");
        client.get().uri("/swagger-ui/index.html").exchange().expectStatus().isOk();
    }

    private List<String> walk(String query, int limit) {
        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode page = get(PATH + query + (cursor == null ? "" : "&cursor=" + cursor), 200);
            assertThat(page.get("items").size()).isBetween(1, limit);
            seen.addAll(slugs(page));
            assertThat(seen).doesNotHaveDuplicates();   // also stops an endless loop
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asString();
        } while (cursor != null);
        return seen;
    }

    private static List<String> slugs(JsonNode page) {
        return page.get("items").valueStream().map(item -> item.get("slug").asString()).toList();
    }

    private JsonNode get(String path, int status) {
        byte[] body = client.get().uri(path).header("Authorization", BEARER).exchange()
                .expectStatus().isEqualTo(status)
                .expectHeader().contentTypeCompatibleWith(
                        status < 400 ? MediaType.APPLICATION_JSON : MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().returnResult().getResponseBody();
        return json.readTree(body);
    }
}
