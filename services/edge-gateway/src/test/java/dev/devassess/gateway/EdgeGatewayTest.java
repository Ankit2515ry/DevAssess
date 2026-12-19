package dev.devassess.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/** The real gateway in front of a small fake challenge-service. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"management.server.port=0",
                "spring.cloud.gateway.server.webflux.httpclient.response-timeout=1s"})
@AutoConfigureWebTestClient
class EdgeGatewayTest {

    private static final HttpServer SERVICE = startFakeService();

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
                    .build();
        }
    }

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry registry) throws IOException {
        String instances = "spring.cloud.discovery.client.simple.instances.";
        int servicePort = SERVICE.getAddress().getPort();
        registry.add(instances + "challenge-service[0].uri", () -> "http://localhost:" + servicePort);
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        registry.add(instances + "stopped-service[0].uri", () -> "http://localhost:" + closedPort);
    }

    @AfterAll
    static void stopFakeService() {
        SERVICE.stop(0);
    }

    @Test
    void forwardsPathAndQueryToTheService() {
        client.get().uri("/api/v1/challenges?limit=2").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("/api/v1/challenges?limit=2");
    }

    @Test
    void leavesErrorsOfTheServiceUnchanged() {
        client.get().uri("/api/v1/challenges/unknown").exchange()
                .expectStatus().isNotFound()
                .expectBody(String.class).isEqualTo("from the service");
    }

    @Test
    void passesTheTraceOnToTheService() {
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";

        client.get().uri("/api/v1/challenges/trace")
                .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01").exchange()
                .expectBody(String.class).value(received -> assertThat(received).contains(traceId));
    }

    @Test
    void stoppedServiceIs503() {
        expectProblem("/test/stopped", 503, "SERVICE_UNAVAILABLE");
    }

    @Test
    void serviceWithoutInstancesIs503() {
        expectProblem("/test/unregistered", 503, "SERVICE_UNAVAILABLE");
    }

    @Test
    void slowServiceIs504() {
        expectProblem("/api/v1/challenges/slow", 504, "GATEWAY_TIMEOUT");
    }

    @Test
    void internalAndUnknownPathsAre404() {
        expectProblem("/internal/v1/sessions", 404, "NOT_FOUND");
        expectProblem("/actuator/health", 404, "NOT_FOUND");
    }

    @Test
    void healthIsOnTheManagementPort() {
        WebTestClient.bindToServer().baseUrl("http://localhost:" + managementPort).build()
                .get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    private void expectProblem(String path, int status, String code) {
        client.get().uri(path).exchange()
                .expectStatus().isEqualTo(status)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.code").isEqualTo(code)
                .jsonPath("$.instance").isEqualTo(path)
                .jsonPath("$.traceId").value(String.class, id -> {
                    if (!id.matches("[0-9a-f]{32}")) {
                        throw new AssertionError("not a trace id: " + id);
                    }
                });
    }

    private static HttpServer startFakeService() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/", exchange -> answer(exchange, 200, exchange.getRequestURI().toString()));
            server.createContext("/api/v1/challenges/unknown", exchange -> answer(exchange, 404, "from the service"));
            server.createContext("/api/v1/challenges/trace", exchange ->
                    answer(exchange, 200, String.valueOf(exchange.getRequestHeaders().getFirst("traceparent"))));
            server.createContext("/api/v1/challenges/slow", exchange -> {
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                answer(exchange, 200, "too late");
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        try (exchange) {
            exchange.sendResponseHeaders(status, body.length());
            exchange.getResponseBody().write(body.getBytes());
        }
    }
}
