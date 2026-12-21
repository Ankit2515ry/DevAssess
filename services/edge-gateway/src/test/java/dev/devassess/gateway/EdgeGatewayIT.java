package dev.devassess.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.devassess.platform.test.TestIdentityProvider;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.FluxExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.testcontainers.containers.GenericContainer;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

/** The real gateway and a real Valkey, with a fake identity-service and a fake challenge-service. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"management.server.port=0", "GATEWAY_CLIENT_SECRET=gateway-secret",
                "devassess.public-url=http://app.test",
                "devassess.rate-limit.sign-in-per-minute=100",
                "spring.cloud.gateway.server.webflux.httpclient.response-timeout=1s"})
@AutoConfigureWebTestClient(timeout = "20s")
class EdgeGatewayIT {

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> VALKEY = new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);

    static {
        VALKEY.start();
        startFakeIdentityService();
    }

    private static final UUID USER = UUID.randomUUID();
    private static final HttpServer SERVICE = startFakeService();

    // what the fake identity-service saw and what it should answer
    private static final Map<String, String> NONCES = new ConcurrentHashMap<>();
    private static final List<String> REVOKED = new CopyOnWriteArrayList<>();
    private static final AtomicInteger RENEWALS = new AtomicInteger();
    private static final AtomicInteger FLAKY_CALLS = new AtomicInteger();
    private static volatile int tokenLifetime;
    private static volatile boolean renewalAllowed;

    @Autowired
    private WebTestClient client;

    @LocalManagementPort
    private int managementPort;

    /** Extra routes to services that are broken in different ways. */
    @TestConfiguration
    static class BrokenRoutes {

        @Bean
        RouteLocator brokenRoutes(RouteLocatorBuilder routes) {
            return routes.routes()
                    .route("stopped", r -> r.path("/test/stopped").uri("lb://stopped-service"))
                    .route("unregistered", r -> r.path("/test/unregistered").uri("lb://nobody-knows-me"))
                    .route("flaky", r -> r.path("/test/flaky")
                            .filters(f -> f.circuitBreaker(c -> c.setName("flaky")
                                    .setFallbackUri("forward:/internal-fallback")
                                    .addStatusCode("500")))
                            .uri("lb://flaky-service"))
                    .build();
        }
    }

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry registry) throws IOException {
        registry.add("devassess.issuer", TestIdentityProvider::issuer);
        String instances = "spring.cloud.discovery.client.simple.instances.";
        int servicePort = SERVICE.getAddress().getPort();
        registry.add(instances + "challenge-service[0].uri", () -> "http://localhost:" + servicePort);
        for (String service : List.of("assessment-service", "workspace-service", "submission-service",
                "leaderboard-service", "notification-service", "activity-service", "ai-assistant-service")) {
            registry.add(instances + service + "[0].uri", () -> startNamedService(service));
        }
        registry.add(instances + "identity-service[0].uri", () -> "http://localhost:" + servicePort);
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        registry.add(instances + "stopped-service[0].uri", () -> "http://localhost:" + closedPort);
        registry.add(instances + "flaky-service[0].uri", EdgeGatewayIT::startFlakyService);
    }

    @BeforeEach
    void reset() {
        tokenLifetime = 600;
        renewalAllowed = true;
        RENEWALS.set(0);
        REVOKED.clear();
    }

    @AfterAll
    static void stop() {
        SERVICE.stop(0);
        VALKEY.stop();
    }

    // ---- sign-in

    @Test
    void withoutASessionTheApiIs401() {
        expectProblem(client, "/api/v1/challenges", 401, "UNAUTHORIZED");
        expectProblem(client, "/api/v1/me", 401, "UNAUTHORIZED");
    }

    @Test
    void signInGivesTheBrowserOnlyAProtectedCookie() {
        FluxExchangeResult<String> start = client.get().uri("/oauth2/authorization/rj").exchange()
                .expectStatus().isFound().returnResult(String.class);
        String authorize = start.getResponseHeaders().getLocation().toString();
        assertThat(authorize).startsWith(TestIdentityProvider.issuer() + "/oauth2/authorize?")
                .contains("code_challenge_method=S256", "client_id=edge-gateway",
                        "redirect_uri=http://app.test/login/oauth2/code/rj");
        ResponseCookie before = start.getResponseCookies().getFirst("RJSESSION");

        FluxExchangeResult<String> finish = callback(authorize, before.getValue());
        ResponseCookie after = finish.getResponseCookies().getFirst("RJSESSION");

        assertThat(finish.getResponseHeaders().getLocation()).hasToString("/");
        assertThat(after.getValue()).isNotEqualTo(before.getValue());   // a stolen old id is useless
        assertThat(after.isHttpOnly()).isTrue();
        assertThat(after.isSecure()).isTrue();
        assertThat(after.getSameSite()).isEqualTo("Lax");
        assertThat(finish.getResponseHeaders().toString()).doesNotContain("eyJ");   // how every JWT starts
    }

    @Test
    void signInWithAWrongStateFails() {
        ResponseCookie session = client.get().uri("/oauth2/authorization/rj").exchange()
                .returnResult(String.class).getResponseCookies().getFirst("RJSESSION");

        client.get().uri("/login/oauth2/code/rj?code=x&state=wrong").cookie("RJSESSION", session.getValue())
                .exchange().expectStatus().isFound().expectHeader().location("/?signin=failed");
    }

    @Test
    void serviceGetsTheTokenButNoCookies() {
        String headers = signedIn().get().uri("/api/v1/challenges/headers")
                .header("Authorization", "Bearer forged").exchange()
                .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();

        assertThat(headers).contains("authorization=[Bearer eyJ").doesNotContain("forged", "cookie", "RJSESSION");
    }

    @Test
    void requestsAtTheSameTimeRenewTheTokenOnce() {
        tokenLifetime = 1;
        WebTestClient browser = signedIn();
        tokenLifetime = 600;

        List<Integer> answers = Flux.range(0, 10).parallel(10).runOn(Schedulers.boundedElastic())
                .map(i -> browser.get().uri("/api/v1/challenges").exchange()
                        .returnResult(String.class).getStatus().value())
                .sequential().collectList().block();

        assertThat(answers).hasSize(10).containsOnly(200);
        assertThat(RENEWALS).hasValue(1);
        browser.get().uri("/api/v1/challenges").exchange().expectStatus().isOk();
        assertThat(RENEWALS).hasValue(1);   // the new token was saved in the session
    }

    @Test
    void signInThatCannotBeRenewedIs401() {
        tokenLifetime = 1;
        WebTestClient browser = signedIn();
        renewalAllowed = false;

        expectProblem(browser, "/api/v1/challenges", 401, "UNAUTHORIZED");
    }

    @Test
    void writeNeedsTheCsrfHeader() {
        WebTestClient browser = signedIn();
        browser.post().uri("/api/v1/challenges").exchange()
                .expectStatus().isForbidden()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");

        withCsrf(browser).post().uri("/api/v1/challenges").exchange().expectStatus().isOk();
    }

    @Test
    void signOutEndsTheSessionAndRevokesTheRefreshToken() {
        WebTestClient browser = withCsrf(signedIn());

        browser.post().uri("/logout").exchange().expectStatus().isNoContent();

        assertThat(REVOKED).hasSize(1).first().asString().startsWith("refresh-");
        expectProblem(browser, "/api/v1/challenges", 401, "UNAUTHORIZED");
    }

    // ---- routing and errors

    @Test
    void forwardsPathAndQueryToTheService() {
        signedIn().get().uri("/api/v1/challenges?limit=2").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("/api/v1/challenges?limit=2");
    }

    @Test
    void sessionPathsReachTheRightService() {
        WebTestClient browser = signedIn();
        for (String path : List.of("/api/v1/sessions", "/api/v1/sessions/1", "/api/v1/me/sessions",
                "/api/v1/contests", "/api/v1/contests/cup", "/api/v1/contests/cup/registrations",
                "/api/v1/admin/contests", "/api/v1/admin/contests/cup:cancel")) {
            browser.get().uri(path).exchange().expectBody(String.class).isEqualTo("assessment-service " + path);
        }
        for (String path : List.of("/api/v1/sessions/1/workspace", "/api/v1/sessions/1/tree",
                "/api/v1/sessions/1/stream-tickets", "/api/v1/sessions/1/visible-tests:run",
                "/api/v1/sessions/1/files/src/main/A%20b.java", "/api/v1/sessions/1/files:move",
                "/api/v1/sessions/1/workspace:resume", "/api/v1/sessions/1/workspace:reset",
                "/api/v1/sessions/1/previews", "/api/v1/sessions/1/changes", "/api/v1/sessions/1/starter/src/A.java",
                "/api/v1/admin/nodes", "/api/v1/admin/sandboxes", "/api/v1/admin/sandboxes/1:kill",
                "/api/v1/admin/warm-pools/java@1")) {
            browser.get().uri(path.replace("%20", " ")).exchange()
                    .expectBody(String.class).isEqualTo("workspace-service " + path);
        }
        for (String path : List.of("/api/v1/sessions/1/submissions", "/api/v1/submissions/1",
                "/api/v1/submissions/1/events", "/api/v1/admin/grading-queue", "/api/v1/admin/graded-versions",
                "/api/v1/admin/submissions/1:regrade", "/api/v1/admin/regrades", "/api/v1/admin/regrades/1",
                "/api/v1/review/results?session=1", "/api/v1/review/sessions/1/submissions",
                "/api/v1/review/submissions/1", "/api/v1/review/submissions/1/changes")) {
            browser.get().uri(path).exchange().expectBody(String.class).isEqualTo("submission-service " + path);
        }
        for (String path : List.of("/api/v1/contests/cup/leaderboard?page=1", "/api/v1/contests/cup/leaderboard/me")) {
            browser.get().uri(path).exchange().expectBody(String.class).isEqualTo("leaderboard-service " + path);
        }
        for (String path : List.of("/api/v1/me/notifications", "/api/v1/me/notifications/1:read",
                "/api/v1/me/notifications:readAll", "/api/v1/me/notifications/stream",
                "/api/v1/me/notification-preferences")) {
            browser.get().uri(path).exchange().expectBody(String.class).isEqualTo("notification-service " + path);
        }
        for (String path : List.of("/api/v1/sessions/1/activity:batch", "/api/v1/review/sessions?contest=cup",
                "/api/v1/review/sessions/1", "/api/v1/review/sessions/1/timeline", "/api/v1/review/sessions/1/integrity")) {
            browser.get().uri(path).exchange().expectBody(String.class).isEqualTo("activity-service " + path);
        }
        for (String path : List.of("/api/v1/sessions/1/assistant/messages",
                "/api/v1/review/sessions/1/assistant/messages")) {
            browser.get().uri(path).exchange().expectBody(String.class).isEqualTo("ai-assistant-service " + path);
        }
        browser.get().uri("/api/v1/admin/audit").exchange().expectBody(String.class).isEqualTo("/api/v1/admin/audit");
        browser.get().uri("/api/v1/me/export").exchange().expectBody(String.class).isEqualTo("/api/v1/me/export");
    }

    @Test
    void gradingEventsAndSubmitMayTakeLongerThanOtherRequests() {
        WebTestClient browser = signedIn();
        for (String path : List.of("/api/v1/submissions/slow/events", "/api/v1/submissions/slow")) {
            browser.get().uri(path).exchange().expectStatus().isOk();
        }
    }

    private static String startFlakyService() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", e -> {
                FLAKY_CALLS.incrementAndGet();
                answer(e, 500, "text/plain", "boom");
            });
            server.start();
            return "http://localhost:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String startNamedService(String name) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", e -> {
                if (e.getRequestURI().getPath().contains("slow")) {
                    waitLongerThanTheTimeout();
                }
                answer(e, 200, "text/plain", name + " " + e.getRequestURI());
            });
            server.start();
            return "http://localhost:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void leavesErrorsOfTheServiceUnchanged() {
        signedIn().get().uri("/api/v1/challenges/unknown").exchange()
                .expectStatus().isNotFound()
                .expectBody(String.class).isEqualTo("from the service");
    }

    @Test
    void passesTheTraceOnToTheService() {
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";

        signedIn().get().uri("/api/v1/challenges/headers")
                .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01").exchange()
                .expectBody(String.class).value(headers -> assertThat(headers).contains("traceparent=[00-" + traceId));
    }

    @Test
    void brokenServicesGiveClearErrors() {
        WebTestClient browser = signedIn();

        expectProblem(browser, "/test/stopped", 503, "SERVICE_UNAVAILABLE");
        expectProblem(browser, "/test/unregistered", 503, "SERVICE_UNAVAILABLE");
        expectProblem(browser, "/api/v1/challenges/slow", 504, "GATEWAY_TIMEOUT");
    }

    @Test
    void circuitBreakerOpensAfterRepeatedFailures() {
        FLAKY_CALLS.set(0);
        WebTestClient browser = signedIn();
        for (int i = 0; i < 5; i++) {
            expectProblem(browser, "/test/flaky", 503, "SERVICE_UNAVAILABLE");
        }
        assertThat(FLAKY_CALLS.get()).isEqualTo(5);

        // Breaker is now open: the 6th call fails fast without reaching the backend
        expectProblem(browser, "/test/flaky", 503, "SERVICE_UNAVAILABLE");
        assertThat(FLAKY_CALLS.get()).isEqualTo(5);
    }

    @Test
    void submissionRateLimiterRejectsBurstBeyondSixPerMinute() {
        WebTestClient browser = withCsrf(signedIn());
        for (int i = 0; i < 6; i++) {
            browser.post().uri("/api/v1/sessions/rate-test/submissions").exchange().expectStatus().isOk();
        }
        browser.post().uri("/api/v1/sessions/rate-test/submissions").exchange()
                .expectStatus().isEqualTo(429);
    }

    @Test
    void internalAndUnknownPathsAre404() {
        expectProblem(signedIn(), "/internal/v1/sessions", 404, "NOT_FOUND");
        expectProblem(client, "/actuator/health", 404, "NOT_FOUND");
    }

    @Test
    void healthIsOnTheManagementPort() {
        WebTestClient.bindToServer().baseUrl("http://localhost:" + managementPort).build()
                .get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    // ---- helpers

    /** A browser after a complete sign-in. */
    private WebTestClient signedIn() {
        FluxExchangeResult<String> start = client.get().uri("/oauth2/authorization/rj").exchange()
                .returnResult(String.class);
        FluxExchangeResult<String> finish = callback(start.getResponseHeaders().getLocation().toString(),
                start.getResponseCookies().getFirst("RJSESSION").getValue());
        String session = finish.getResponseCookies().getFirst("RJSESSION").getValue();
        return client.mutate().defaultCookie("RJSESSION", session).build();
    }

    /** Does what the page does: reads the XSRF-TOKEN cookie and sends it as a header. */
    private WebTestClient withCsrf(WebTestClient browser) {
        String token = browser.get().uri("/api/v1/challenges").exchange().returnResult(String.class)
                .getResponseCookies().getFirst("XSRF-TOKEN").getValue();
        return browser.mutate().defaultCookie("XSRF-TOKEN", token).defaultHeader("X-XSRF-TOKEN", token).build();
    }

    /** The browser comes back from identity-service with a code. */
    private FluxExchangeResult<String> callback(String authorizeUrl, String session) {
        var parameters = UriComponentsBuilder.fromUriString(authorizeUrl).build().getQueryParams();
        String code = UUID.randomUUID().toString();
        NONCES.put(code, URLDecoder.decode(parameters.getFirst("nonce"), StandardCharsets.UTF_8));
        String state = URLDecoder.decode(parameters.getFirst("state"), StandardCharsets.UTF_8);
        return client.get()
                .uri(uri -> uri.path("/login/oauth2/code/rj").queryParam("code", code)
                        .queryParam("state", "{state}").build(state))
                .cookie("RJSESSION", session).exchange()
                .expectStatus().isFound().returnResult(String.class);
    }

    private static void expectProblem(WebTestClient browser, String path, int status, String code) {
        browser.get().uri(path).exchange()
                .expectStatus().isEqualTo(status)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.code").isEqualTo(code)
                .jsonPath("$.instance").isEqualTo(path)
                .jsonPath("$.traceId").value(String.class, id -> assertThat(id).matches("[0-9a-f]{32}"));
    }

    private static void startFakeIdentityService() {
        TestIdentityProvider.handle("/oauth2/token", exchange -> {
            Map<String, String> form = form(exchange);
            boolean renewal = form.get("grant_type").equals("refresh_token");
            if (renewal) {
                RENEWALS.incrementAndGet();
                if (!renewalAllowed) {
                    answer(exchange, 400, "application/json", "{\"error\": \"invalid_grant\"}");
                    return;
                }
            }
            String nonce = renewal ? "" : NONCES.remove(form.get("code"));
            String idToken = TestIdentityProvider.token(USER, c -> c.audience("edge-gateway").claim("nonce", nonce));
            answer(exchange, 200, "application/json", """
                    {"access_token": "%s", "refresh_token": "refresh-%s", "id_token": "%s",
                     "token_type": "Bearer", "expires_in": %d, "scope": "openid"}
                    """.formatted(TestIdentityProvider.token(USER, "CANDIDATE"), UUID.randomUUID(), idToken,
                    tokenLifetime));
        });
        TestIdentityProvider.handle("/oauth2/revoke", exchange -> {
            REVOKED.add(form(exchange).get("token"));
            answer(exchange, 200, "application/json", "");
        });
    }

    private static HttpServer startFakeService() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/", e -> answer(e, 200, "text/plain", e.getRequestURI().toString()));
            server.createContext("/api/v1/challenges/unknown", e -> answer(e, 404, "text/plain", "from the service"));
            server.createContext("/api/v1/challenges/headers", e -> {
                StringBuilder headers = new StringBuilder();
                e.getRequestHeaders().forEach((name, values) ->
                        headers.append(name.toLowerCase()).append('=').append(values).append('\n'));
                answer(e, 200, "text/plain", headers.toString());
            });
            server.createContext("/api/v1/challenges/slow", e -> {
                waitLongerThanTheTimeout();
                answer(e, 200, "text/plain", "too late");
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void waitLongerThanTheTimeout() {
        try {
            Thread.sleep(3000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static Map<String, String> form(HttpExchange exchange) throws IOException {
        Map<String, String> form = new ConcurrentHashMap<>();
        for (String pair : new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&")) {
            String[] parts = pair.split("=", 2);
            form.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        return form;
    }

    private static void answer(HttpExchange exchange, int status, String type, String body) throws IOException {
        try (exchange) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", type);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
