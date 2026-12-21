package dev.devassess.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.devassess.identity.infra.persistence.ExpiredSignInCleanup;
import dev.devassess.platform.test.PostgresIntegrationTest;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The complete sign-in over HTTP, with a small fake GitHub and a real PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"devassess.issuer=http://identity.test", "devassess.public-url=http://app.test",
                "GATEWAY_CLIENT_SECRET=gateway-secret", "ASSESSMENT_CLIENT_SECRET=assessment-secret",
                "SUBMISSION_CLIENT_SECRET=submission-secret", "CHALLENGE_CLI_SECRET=cli-secret",
                "AI_ASSISTANT_CLIENT_SECRET=tutor-secret",
                "management.server.port=0",
                "spring.kafka.bootstrap-servers=localhost:1"})   // no Kafka: signing in must work without it
class SignInFlowIT extends PostgresIntegrationTest {

    private static final String CALLBACK = "http://app.test/login/oauth2/code/rj";
    private static final String VERIFIER = "a-long-random-text-that-only-the-gateway-knows-123456";

    private static final HttpServer GITHUB = startGitHub();
    private static volatile String account;
    private static volatile String emails;

    private final HttpClient http = HttpClient.newHttpClient();   // does not follow redirects
    private final JsonMapper json = new JsonMapper();
    private final Map<String, String> cookies = new HashMap<>();

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private ExpiredSignInCleanup cleanup;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) throws Exception {
        String url = "http://localhost:" + GITHUB.getAddress().getPort();
        String provider = "spring.security.oauth2.client.provider.github.";
        registry.add(provider + "authorization-uri", () -> url + "/login/oauth/authorize");
        registry.add(provider + "token-uri", () -> url + "/login/oauth/access_token");
        registry.add(provider + "user-info-uri", () -> url + "/user");

        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        Path pem = Files.createTempFile("signing-key", ".pem");
        pem.toFile().deleteOnExit();
        Files.writeString(pem, "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n");
        registry.add("devassess.signing-key", () -> pem.toUri().toString());
    }

    @BeforeEach
    void newPerson() {
        jdbc.sql("DELETE FROM users").update();
        gitHubAccount(1, "Asha", "asha@example.test", true);
    }

    @AfterAll
    static void stopGitHub() {
        GITHUB.stop(0);
    }

    @Test
    void signsInAndReturnsTokensForOurUser() throws Exception {
        JsonNode tokens = exchange(signIn());

        JWTClaimsSet claims = claims(tokens, "access_token");
        assertThat(UUID.fromString(claims.getSubject()).version()).isEqualTo(7);
        assertThat(claims.getIssuer()).isEqualTo("http://identity.test");
        assertThat(claims.getAudience()).containsExactly("devassess-api");
        assertThat(claims.getStringListClaim("roles")).containsExactly("CANDIDATE");
        assertThat(Duration.between(claims.getIssueTime().toInstant(), claims.getExpirationTime().toInstant()))
                .isEqualTo(Duration.ofMinutes(10));

        HttpResponse<String> me = getMe(tokens.get("access_token").asString());
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(json.readTree(me.body()).get("displayName").asString()).isEqualTo("Asha");
        assertThat(json.readTree(me.body()).get("email").asString()).isEqualTo("asha@example.test");
    }

    @Test
    void otherServicesLearnAboutThePerson() throws Exception {
        signIn();
        gitHubAccount(1, "Asha K", "asha@example.test", true);
        signIn();

        assertThat(jdbc.sql("""
                SELECT event_type || ' ' || (payload #>> '{data,displayName}') || ' ' || (payload #>> '{data,email}')
                FROM outbox WHERE msg_key = (SELECT id::text FROM users) ORDER BY seq
                """).query(String.class).list())
                .containsExactly("UserRegistered Asha asha@example.test", "UserUpdated Asha K asha@example.test");
    }

    @Test
    void apiRefusesMissingAndIdTokens() throws Exception {
        assertThat(getMe("").statusCode()).isEqualTo(401);
        assertThat(getMe(exchange(signIn()).get("id_token").asString()).statusCode()).isEqualTo(401);
    }

    @Test
    void refreshTokenWorksOnlyOnce() throws Exception {
        String first = exchange(signIn()).get("refresh_token").asString();

        HttpResponse<String> renewed = refresh(first);
        assertThat(renewed.statusCode()).isEqualTo(200);
        assertThat(json.readTree(renewed.body()).get("refresh_token").asString()).isNotEqualTo(first);
        assertThat(refresh(first).statusCode()).isEqualTo(400);
    }

    @Test
    void revokedRefreshTokenNoLongerWorks() throws Exception {
        String token = exchange(signIn()).get("refresh_token").asString();

        assertThat(post("/oauth2/revoke", Map.of("token", token)).statusCode()).isEqualTo(200);
        assertThat(refresh(token).statusCode()).isEqualTo(400);
    }

    @Test
    void codeNeedsTheVerifierOfTheSameClient() throws Exception {
        HttpResponse<String> response = post("/oauth2/token", Map.of("grant_type", "authorization_code",
                "code", signIn(), "redirect_uri", CALLBACK, "code_verifier", "x".repeat(50)));

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void unknownReturnAddressIsRefused() throws Exception {
        HttpResponse<String> response = get(authorizeUrl("http://evil.test/callback"));

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void ourSessionEndsWithTheSignIn() throws Exception {
        signIn();

        assertThat(location(get(authorizeUrl(CALLBACK)))).endsWith("/oauth2/authorization/github");
    }

    @Test
    void samePersonIsTheSameUserAndKeepsOneRow() throws Exception {
        String first = userId();
        gitHubAccount(1, "Asha K", "new@example.test", true);

        assertThat(userId()).isEqualTo(first);
        assertThat(jdbc.sql("SELECT display_name FROM users").query(String.class).list()).containsExactly("Asha K");
    }

    @Test
    void onlyAVerifiedEmailLinksAccounts() throws Exception {
        String asha = userId();
        gitHubAccount(2, "Attacker", "asha@example.test", false);
        assertThat(userId()).isNotEqualTo(asha);

        gitHubAccount(3, "Asha at work", "ASHA@example.test", true);
        assertThat(userId()).isEqualTo(asha);
    }

    @Test
    void suspendedUserIsStopped() throws Exception {
        JsonNode tokens = exchange(signIn());
        jdbc.sql("UPDATE users SET status = 'SUSPENDED'").update();

        assertThat(refresh(tokens.get("refresh_token").asString()).statusCode()).isEqualTo(400);
        assertThat(getMe(tokens.get("access_token").asString()).statusCode()).isEqualTo(401);
        assertThat(returnFromGitHub()).isEqualTo("http://app.test/?signin=failed");
        assertThat(jdbc.sql("SELECT action FROM audit_log ORDER BY at").query(String.class).list())
                .contains("SIGN_IN", "SIGN_IN_FAILED");
    }

    @Test
    void reusingAnOldRefreshTokenRevokesTheWholeChain() throws Exception {
        jdbc.sql("DELETE FROM oauth2_authorization").update();
        JsonNode first = exchange(signIn());
        UUID user = UUID.fromString(claims(first, "access_token").getSubject());
        String oldRefresh = first.get("refresh_token").asString();

        HttpResponse<String> rotatedResponse = refresh(oldRefresh);
        assertThat(rotatedResponse.statusCode()).as(rotatedResponse.body()).isEqualTo(200);
        String newRefresh = json.readTree(rotatedResponse.body()).get("refresh_token").asString();

        // Replaying the old refresh token fails and deletes the entire authorization row
        assertThat(refresh(oldRefresh).statusCode()).isEqualTo(400);
        assertThat(jdbc.sql("SELECT count(*) FROM oauth2_authorization").query(Integer.class).single()).isZero();
        // The newer refresh token from the same sign-in is now revoked too
        assertThat(refresh(newRefresh).statusCode()).isEqualTo(400);
        assertThat(jdbc.sql("""
                SELECT action FROM audit_log WHERE action = 'REFRESH_TOKEN_REUSED' AND actor_id = :user
                """).param("user", user).query(String.class).list()).hasSize(1);
    }

    @Test
    void exportReturnsAccountDataAndDeleteAnonymizesAndRevokesTokens() throws Exception {
        JsonNode tokens = exchange(signIn());
        String access = tokens.get("access_token").asString();
        String refresh = tokens.get("refresh_token").asString();
        UUID user = UUID.fromString(claims(tokens, "access_token").getSubject());

        HttpResponse<String> export = http.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/me/export"))
                .header("Authorization", "Bearer " + access).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(export.statusCode()).isEqualTo(200);
        assertThat(export.headers().firstValue("Content-Disposition").orElse(""))
                .contains("devassess-data.json");
        JsonNode body = json.readTree(export.body());
        assertThat(body.at("/account/displayName").asString()).isEqualTo("Asha");
        assertThat(body.at("/account/providers/0/provider").asString()).isEqualTo("github");

        HttpResponse<String> deleted = http.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/me"))
                .header("Authorization", "Bearer " + access).DELETE().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(deleted.statusCode()).isEqualTo(204);

        assertThat(jdbc.sql("SELECT status FROM users WHERE id = :id").param("id", user)
                .query(String.class).single()).isEqualTo("DELETING");
        assertThat(jdbc.sql("SELECT display_name FROM users WHERE id = :id").param("id", user)
                .query(String.class).single()).isEqualTo("deleted user");
        assertThat(jdbc.sql("SELECT count(*) FROM user_identities WHERE user_id = :id").param("id", user)
                .query(Integer.class).single()).isZero();
        assertThat(refresh(refresh).statusCode()).isEqualTo(400);
        assertThat(getMe(access).statusCode()).isEqualTo(401);
        assertThat(jdbc.sql("SELECT event_type FROM outbox WHERE msg_key = :key")
                .param("key", user.toString()).query(String.class).list()).contains("UserDeletionRequested");
        assertThat(jdbc.sql("SELECT action FROM audit_log WHERE actor_id = :id")
                .param("id", user).query(String.class).list()).contains("DATA_EXPORTED", "ACCOUNT_DELETED");
    }

    @Test
    void serviceGetsATokenWithOnlyItsScope() throws Exception {
        HttpResponse<String> response = post("/oauth2/token", "assessment-service:assessment-secret",
                Map.of("grant_type", "client_credentials", "scope", "challenge.read"));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);

        JWTClaimsSet claims = claims(json.readTree(response.body()), "access_token");
        assertThat(claims.getSubject()).isEqualTo("assessment-service");
        assertThat(claims.getAudience()).containsExactly("devassess-api");
        assertThat(claims.getClaim("roles")).isNull();
        assertThat(claims.getClaim("scope")).asString().contains("challenge.read");
        // It is not a user, so the API for users is closed
        assertThat(getMe(json.readTree(response.body()).get("access_token").asString()).statusCode()).isEqualTo(403);

        assertThat(post("/oauth2/token", "assessment-service:assessment-secret",
                Map.of("grant_type", "client_credentials", "scope", "admin")).statusCode()).isEqualTo(400);

        // Each program can do only its own part: the CLI publishes, submission-service asks for snapshots
        assertThat(clientToken("challenge-cli:cli-secret", "challenge.publish")).isEqualTo(200);
        assertThat(clientToken("challenge-cli:cli-secret", "workspace.snapshots")).isEqualTo(400);
        assertThat(clientToken("submission-service:submission-secret",
                "assessment.permits workspace.snapshots challenge.read")).isEqualTo(200);
        assertThat(clientToken("submission-service:submission-secret", "challenge.publish")).isEqualTo(400);
        // The tutor can only read
        assertThat(clientToken("ai-assistant-service:tutor-secret",
                "assessment.read workspace.read challenge.read")).isEqualTo(200);
        assertThat(clientToken("ai-assistant-service:tutor-secret", "workspace.snapshots")).isEqualTo(400);
    }

    private int clientToken(String client, String scope) throws Exception {
        return post("/oauth2/token", client, Map.of("grant_type", "client_credentials", "scope", scope)).statusCode();
    }

    @Test
    void cleanupDeletesOnlyExpiredSignIns() throws Exception {
        jdbc.sql("DELETE FROM oauth2_authorization").update();
        exchange(signIn());
        exchange(signIn());
        jdbc.sql("""
                UPDATE oauth2_authorization SET refresh_token_expires_at = now() - interval '2 days'
                WHERE id = (SELECT min(id) FROM oauth2_authorization)
                """).update();

        assertThat(cleanup.deleteExpired()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM oauth2_authorization").query(Integer.class).single()).isEqualTo(1);
    }

    // ---- the steps a browser and the gateway take

    private String userId() throws Exception {
        return claims(exchange(signIn()), "access_token").getSubject();
    }

    /** Returns the code that the browser would carry to the gateway. */
    private String signIn() throws Exception {
        String target = location(get(returnFromGitHub()));
        assertThat(target).startsWith(CALLBACK + "?").contains("state=s%2F1");
        return parameter(target, "code");
    }

    /** From the gateway's request to GitHub and back. Returns where the browser goes next. */
    private String returnFromGitHub() throws Exception {
        cookies.clear();
        String toGitHub = location(get(location(get(authorizeUrl(CALLBACK)))));
        assertThat(toGitHub).contains("/login/oauth/authorize?");
        return location(get("/login/oauth2/code/github?code=from-github&state="
                + encode(parameter(toGitHub, "state"))));
    }

    private static String authorizeUrl(String callback) throws Exception {
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII)));
        return "/oauth2/authorize?response_type=code&client_id=edge-gateway&scope=openid&nonce=n&state=s%2F1"
                + "&code_challenge_method=S256&code_challenge=" + challenge + "&redirect_uri=" + encode(callback);
    }

    private JsonNode exchange(String code) throws Exception {
        HttpResponse<String> response = post("/oauth2/token", Map.of("grant_type", "authorization_code",
                "code", code, "redirect_uri", CALLBACK, "code_verifier", VERIFIER));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private HttpResponse<String> refresh(String token) throws Exception {
        return post("/oauth2/token", Map.of("grant_type", "refresh_token", "refresh_token", token));
    }

    private HttpResponse<String> getMe(String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/me"));
        if (!token.isEmpty()) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, Map<String, String> form) throws Exception {
        return post(path, "edge-gateway:gateway-secret", form);
    }

    private HttpResponse<String> post(String path, String client, Map<String, String> form) throws Exception {
        String body = form.entrySet().stream().map(e -> e.getKey() + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
        String credentials = Base64.getEncoder().encodeToString(client.getBytes());
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Basic " + credentials)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String url) throws Exception {
        URI uri = URI.create(url.startsWith("http") ? url : "http://localhost:" + port + url);
        HttpRequest.Builder request = HttpRequest.newBuilder(uri);
        if (!cookies.isEmpty()) {
            request.header("Cookie", cookies.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                    .collect(Collectors.joining("; ")));
        }
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        for (String cookie : response.headers().allValues("Set-Cookie")) {
            String[] pair = cookie.split(";", 2)[0].split("=", 2);
            cookies.put(pair[0], pair[1]);
        }
        return response;
    }

    private static String location(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(302);
        return response.headers().firstValue("Location").orElseThrow();
    }

    private static String parameter(String url, String name) {
        String value = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst(name);
        return java.net.URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static JWTClaimsSet claims(JsonNode tokens, String name) throws Exception {
        return SignedJWT.parse(tokens.get(name).asString()).getJWTClaimsSet();
    }

    // ---- fake GitHub

    private static void gitHubAccount(int id, String name, String email, boolean verified) {
        account = """
                {"id": %d, "login": "user%d", "name": "%s", "avatar_url": "http://pictures.test/%d"}
                """.formatted(id, id, name, id);
        emails = """
                [{"email": "%s", "primary": true, "verified": %s}]
                """.formatted(email, verified);
    }

    private static HttpServer startGitHub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/login/oauth/access_token", e -> answer(e,
                    "{\"access_token\": \"github-token\", \"token_type\": \"bearer\", \"scope\": \"read:user\"}"));
            server.createContext("/user", e -> answer(e, account));
            server.createContext("/user/emails", e -> answer(e, emails));
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void answer(HttpExchange exchange, String body) throws IOException {
        try (exchange) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
