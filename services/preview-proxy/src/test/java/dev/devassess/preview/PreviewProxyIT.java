package dev.devassess.preview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.netty.handler.codec.http.HttpHeaderNames;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

/**
 * The real proxy and a real Valkey, with a fake node agent. The requests are written by hand,
 * because Java's HTTP client does not allow a Host header of our choice.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"management.server.port=0", "devassess.preview.domain=preview.test",
                "devassess.preview.app-origin=http://app.test",
                "devassess.preview.agent-secret=a-secret-only-for-this-test"})
class PreviewProxyIT {

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> VALKEY = new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);

    private static final List<String> AGENT_SAW = new CopyOnWriteArrayList<>();
    private static final DisposableServer AGENT;

    static {
        VALKEY.start();
        AGENT = HttpServer.create().port(0).handle((request, response) -> {
            String target = request.requestHeaders().get("Rj-Target");
            AGENT_SAW.add(request.method() + " " + request.uri() + "\n" + request.requestHeaders().entries());
            if (request.requestHeaders().contains(HttpHeaderNames.UPGRADE)) {
                return response.sendWebsocket((in, out) -> out.sendObject(in.receiveFrames().map(f -> f.retain())));
            }
            return switch (target) {
                case "/down" -> response.status(502).header("Rj-Error", "NOTHING_LISTENS").send();
                case "/broken" -> response.status(502).sendString(Mono.just("the program's own 502"));
                case "/slow" -> response.sendString(Flux.just("first ", "second").delayElements(Duration.ofMillis(700)));
                default -> response.status(201).header("X-Frame-Options", "DENY").header("X-App", "yes")
                        .header("Content-Security-Policy", "default-src 'self'")
                        .header("Access-Control-Allow-Origin", "*")
                        .addHeader("Set-Cookie", "a=1; Domain=preview.test; Path=/").addHeader("Set-Cookie", "b=2")
                        .sendString(request.receive().aggregate().asString().defaultIfEmpty("nothing")
                                .map(body -> "got: " + body));
            };
        }).bindNow();
    }

    private final String token = UUID.randomUUID().toString().replace("-", "");
    private final UUID sandbox = UUID.randomUUID();

    @Autowired
    private StringRedisTemplate redis;
    @LocalServerPort
    private int port;
    @LocalManagementPort
    private int managementPort;

    @BeforeEach
    void preview() {
        AGENT_SAW.clear();
        redis.opsForHash().putAll("preview:" + token, Map.of("sandboxId", sandbox.toString(), "port", "8000",
                "userId", UUID.randomUUID().toString()));
        redis.opsForHash().putAll("route:sbx:" + sandbox, Map.of("agentUrl", "http://localhost:" + AGENT.port()));
    }

    @AfterAll
    static void stop() {
        AGENT.disposeNow();
    }

    @Test
    void passesTheRequestOnAndProtectsTheAnswer() throws IOException {
        String answer = send("POST /items/a%20b?q=%2F HTTP/1.1", host(), """
                Cookie: theme=dark
                Authorization: Bearer of-the-app
                Rj-Host: faked
                Content-Length: 4
                """, "abcd");

        assertThat(answer).startsWith("HTTP/1.1 201").contains("got: abcd", "X-App: yes",
                "Content-Security-Policy: default-src 'self'", "Content-Security-Policy: frame-ancestors http://app.test",
                "Referrer-Policy: same-origin", "X-Robots-Tag: noindex, nofollow", "Set-Cookie: a=1; Path=/",
                "Set-Cookie: b=2").doesNotContain("X-Frame-Options", "Domain=", "secret");
        assertThat(AGENT_SAW).singleElement().asString()
                .contains("POST /v1/sandboxes/" + sandbox + "/ports/8000\n", "Rj-Target=/items/a%20b?q=%2F",
                        "Rj-Host=" + host(), "Cookie=theme=dark", "Rj-Authorization=Bearer of-the-app",
                        "Authorization=Bearer a-secret-only-for-this-test").doesNotContain("faked");
    }

    @Test
    void healthIsOnItsOwnPort() throws IOException {
        var health = (HttpURLConnection) URI.create("http://localhost:" + managementPort + "/actuator/health")
                .toURL().openConnection();
        assertThat(health.getResponseCode()).isEqualTo(200);
        assertThat(send("GET /actuator/health HTTP/1.1", "localhost", "", "")).startsWith("HTTP/1.1 404");
    }

    @Test
    void unknownAddressesAreNotFound() throws IOException {
        for (String host : List.of("f".repeat(32) + ".preview.test", "preview.test", "localhost", token + ".evil.test",
                "x." + token + ".preview.test", token.toUpperCase() + "x.preview.test")) {
            assertThat(send("GET / HTTP/1.1", host, "", "")).as(host).startsWith("HTTP/1.1 404")
                    .contains("This preview does not exist");
        }
        redis.delete("route:sbx:" + sandbox);   // the session is over
        assertThat(send("GET / HTTP/1.1", host(), "", "")).startsWith("HTTP/1.1 404");
        assertThat(AGENT_SAW).isEmpty();
    }

    @Test
    void errorsAreExplained() throws IOException {
        assertThat(send("GET /down HTTP/1.1", host(), "", "")).startsWith("HTTP/1.1 502")
                .contains("Nothing is running on this port yet", "frame-ancestors http://app.test");
        assertThat(send("GET /broken HTTP/1.1", host(), "", "")).contains("the program's own 502");
        redis.opsForHash().put("route:sbx:" + sandbox, "agentUrl", "http://localhost:1");
        assertThat(send("GET / HTTP/1.1", host(), "", "")).startsWith("HTTP/1.1 502")
                .contains("The workspace cannot be reached");
    }

    @Test
    void onlyOurPageMayUseTheApiTester() throws IOException {
        String preflight = send("OPTIONS /items HTTP/1.1", host(), """
                Origin: http://app.test
                Access-Control-Request-Method: PUT
                Access-Control-Request-Headers: content-type
                """, "");
        assertThat(preflight).startsWith("HTTP/1.1 204").contains("Access-Control-Allow-Origin: http://app.test",
                "PUT", "Access-Control-Allow-Headers: content-type");
        assertThat(AGENT_SAW).isEmpty();

        // A question of another page is for the program itself
        send("OPTIONS /items HTTP/1.1", host(),
                "Origin: http://evil.test\nAccess-Control-Request-Method: PUT\n", "");
        assertThat(AGENT_SAW.getLast()).contains("Origin=http://evil.test");
        AGENT_SAW.clear();

        String tester = send("GET /items HTTP/1.1", host(), "Origin: http://app.test\n", "");
        assertThat(tester).contains("Access-Control-Allow-Origin: http://app.test")
                .doesNotContain("Access-Control-Allow-Origin: *", "Allow-Credentials");
        assertThat(AGENT_SAW.getLast()).doesNotContain("Origin=");

        // For others, only the headers of the program itself count
        assertThat(send("GET /items HTTP/1.1", host(), "Origin: http://evil.test\n", ""))
                .doesNotContain("http://evil.test", "Access-Control-Expose-Headers");
        assertThat(AGENT_SAW.getLast()).contains("Origin=http://evil.test");
    }

    @Test
    void partsOfAnAnswerArriveAtOnce() throws IOException {
        try (Socket socket = open("GET /slow HTTP/1.1", host(), "", "")) {
            socket.setSoTimeout(10_000);
            StringBuilder seen = new StringBuilder();
            while (!seen.toString().contains("first ")) {
                seen.append((char) socket.getInputStream().read());
            }
            assertThat(seen.toString()).doesNotContain("second");
        }
    }

    @Test
    void webSocketsArePassedOn() throws Exception {
        try (Socket socket = open("GET /live HTTP/1.1", host(), """
                Upgrade: websocket
                Sec-WebSocket-Version: 13
                Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==
                """, "")) {
            socket.setSoTimeout(10_000);
            StringBuilder head = new StringBuilder();
            while (!head.toString().endsWith("\r\n\r\n")) {
                head.append((char) socket.getInputStream().read());
            }
            assertThat(head.toString()).startsWith("HTTP/1.1 101");
            // A frame with the text "hi", hidden with the mask 0 0 0 0
            socket.getOutputStream().write(new byte[] {(byte) 0x81, (byte) 0x82, 0, 0, 0, 0, 'h', 'i'});
            assertThat(socket.getInputStream().readNBytes(4)).isEqualTo(new byte[] {(byte) 0x81, 2, 'h', 'i'});
        }
        await().until(() -> AGENT_SAW.getLast().contains("Rj-Target=/live"));
    }

    private String host() {
        return token + ".preview.test";
    }

    private String send(String first, String host, String headers, String body) throws IOException {
        try (Socket socket = open(first, host, headers + "Connection: close\n", body)) {
            socket.setSoTimeout(20_000);
            ByteArrayOutputStream answer = new ByteArrayOutputStream();
            socket.getInputStream().transferTo(answer);
            return answer.toString(StandardCharsets.UTF_8);
        }
    }

    private Socket open(String first, String host, String headers, String body) throws IOException {
        Socket socket = new Socket(InetAddress.getLoopbackAddress(), port);
        String extra = headers.contains("Upgrade") ? "Connection: Upgrade\n" : "";
        String head = first + "\nHost: " + host + "\n" + headers + extra + "\n";
        socket.getOutputStream().write((head.replace("\n", "\r\n") + body).getBytes(StandardCharsets.UTF_8));
        return socket;
    }
}
