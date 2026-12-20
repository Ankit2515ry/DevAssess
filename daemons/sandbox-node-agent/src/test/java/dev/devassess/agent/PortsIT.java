package dev.devassess.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.exception.NotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** A real program in a real container without a network, reached through the agent. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"devassess.agent.secret=" + PortsIT.SECRET, "devassess.agent.node-id=agent-ports-it",
                "devassess.agent.url=http://localhost:1", "devassess.agent.workspace-service=http://localhost:1",
                "devassess.agent.runtime=runc", "devassess.agent.capacity-mb=1024",
                "devassess.agent.data-dir=target/ports-it", "devassess.agent.s3.endpoint=http://localhost:1",
                "devassess.agent.s3.access-key=a", "devassess.agent.s3.secret-key=b", "management.server.port=0"})
@DisabledIf(value = "insideAContainer", disabledReason = "Docker mounts folders of the host")
class PortsIT {

    static final String SECRET = "a-secret-only-for-this-test";
    private static final String IMAGE = "devassess-stacks/node-express:1";

    private static final String PROGRAM = """
            const http = require('node:http');
            const server = http.createServer((req, res) => {
              if (req.url === '/slow') {
                res.writeHead(200, { 'Content-Type': 'text/plain' });
                res.write('first ');
                setTimeout(() => res.end('second'), 1500);
              } else if (req.url === '/nothing') {
                req.socket.destroy();
              } else if (req.url === '/forever') {
                res.writeHead(200);
                setInterval(() => res.write('x'), 100);
              } else {
                let body = '';
                req.on('data', part => body += part);
                req.on('end', () => {
                  res.writeHead(201, [['Set-Cookie', 'a=1'], ['Set-Cookie', 'b=2'], ['X-Frame-Options', 'DENY']]);
                  res.end(JSON.stringify({ method: req.method, url: req.url, headers: req.headers, body }));
                });
              }
            });
            server.on('upgrade', (req, socket) => {
              const accept = require('node:crypto').createHash('sha1')
                .update(req.headers['sec-websocket-key'] + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
              socket.write('HTTP/1.1 101 Switching Protocols\\r\\nUpgrade: websocket\\r\\nConnection: Upgrade\\r\\n'
                + 'Sec-WebSocket-Accept: ' + accept + '\\r\\n\\r\\n');
              socket.on('data', () => socket.write(Buffer.concat([Buffer.from([0x81, 5]), Buffer.from('hello')])));
              socket.on('error', () => {});
            });
            server.listen(Number(process.argv[2]), process.argv[3]);
            """;

    private final UUID id = UUID.randomUUID();
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @Autowired
    private Sandboxes sandboxes;
    @Autowired
    private Activity activity;
    @Autowired
    private DockerClient docker;
    @LocalServerPort
    private int port;

    static boolean insideAContainer() {
        return Files.exists(Path.of("/.dockerenv"));
    }

    @BeforeEach
    void startProgram() throws Exception {
        boolean image = true;
        try {
            docker.inspectImageCmd(IMAGE).exec();
        } catch (NotFoundException e) {
            image = false;
        }
        assumeTrue(image, "Run dev/challenge.sh images first: it builds " + IMAGE);
        sandboxes.create(id, IMAGE, 512);
        Files.writeString(Path.of("target/ports-it/workspaces/" + id + "/app.js"), PROGRAM);
        sandboxes.execute(id, "sh", "-c", "node app.js 3000 127.0.0.1 & node app.js 3001 ::1 & "
                + "echo 'no http' > /dev/null; sleep 1");
    }

    @AfterEach
    void removeSandbox() throws IOException {
        sandboxes.destroy(id);
    }

    @Test
    void passesRequestsAndAnswersOn() throws Exception {
        var answer = http.send(request(3000, "/api/items?q=a%20b&x=%2F")
                .header("Rj-Host", "abc.preview.localhost:8091").header("Rj-Authorization", "Bearer of-the-app")
                .header("Cookie", "theme=dark").header("Content-Type", "application/x-www-form-urlencoded")
                .PUT(HttpRequest.BodyPublishers.ofString("name=Asha&é=1")).build(), HttpResponse.BodyHandlers.ofString());

        assertThat(answer.statusCode()).isEqualTo(201);
        assertThat(answer.headers().allValues("set-cookie")).containsExactly("a=1", "b=2");
        assertThat(answer.headers().firstValue("rj-error")).isEmpty();
        assertThat(answer.body()).contains("\"method\":\"PUT\"", "\"url\":\"/api/items?q=a%20b&x=%2F\"",
                "\"body\":\"name=Asha&é=1\"", "\"host\":\"abc.preview.localhost:8091\"", "\"cookie\":\"theme=dark\"",
                "\"authorization\":\"Bearer of-the-app\"").doesNotContain(SECRET, "rj-");
        assertThat(activity.idleSeconds(id)).isLessThan(30);

        // A body without a known length, and a program that listens only on the IPv6 address
        var chunked = http.send(request(3001, "/")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> InputStream.nullInputStream())).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(chunked.body()).contains("\"method\":\"POST\"");
        var head = http.send(request(3000, "/").method("HEAD", HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(head.statusCode()).isEqualTo(201);
    }

    @Test
    void partsOfAnAnswerArriveAtOnce() throws Exception {
        long start = System.nanoTime();
        try (InputStream body = http.send(request(3000, "/slow").build(), HttpResponse.BodyHandlers.ofInputStream()).body()) {
            assertThat(new String(body.readNBytes(6), StandardCharsets.UTF_8)).isEqualTo("first ");
            long first = System.nanoTime();
            assertThat(new String(body.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("second");
            assertThat(System.nanoTime() - first).isGreaterThan(Duration.ofMillis(700).toNanos());
            assertThat(first - start).isPositive();
        }
    }

    @Test
    void webSocketsWork() throws Exception {
        var received = new CompletableFuture<String>();
        WebSocket socket = http.newWebSocketBuilder().header("Authorization", "Bearer " + SECRET)
                .header("Rj-Target", "/live").buildAsync(URI.create("ws://localhost:" + port + path(3000)),
                        new WebSocket.Listener() {
                            @Override
                            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                                received.complete(data.toString());
                                return null;
                            }
                        }).join();
        Thread.sleep(500);   // longer than any request: the connection must stay open
        socket.sendText("anybody?", true).join();
        assertThat(received.get(10, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo("hello");
        assertThat(helpers()).isPositive();
        socket.abort();
        await().atMost(Duration.ofSeconds(15)).until(() -> helpers() == 0);
    }

    @Test
    void errorsSayWhatIsWrong() throws Exception {
        assertError(request(4000, "/").build(), 502, "NOTHING_LISTENS");
        assertError(request(3000, "/nothing").build(), 502, "NO_ANSWER");
        assertError(request(3000, "no-slash").build(), 400, "BAD_REQUEST");
        assertError(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/sandboxes/" + UUID.randomUUID()
                + "/ports/3000")).header("Authorization", "Bearer " + SECRET).header("Rj-Target", "/").build(),
                404, "SANDBOX_NOT_FOUND");
        var noSecret = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path(3000)))
                .header("Rj-Target", "/").build(), HttpResponse.BodyHandlers.discarding());
        assertThat(noSecret.statusCode()).isEqualTo(401);
    }

    @Test
    void manyRequestsAtOnceLeaveNothingBehind() throws Exception {
        List<CompletableFuture<HttpResponse<String>>> answers = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            answers.add(http.sendAsync(request(3000, "/page/" + i).build(), HttpResponse.BodyHandlers.ofString()));
        }
        for (int i = 0; i < 40; i++) {
            assertThat(answers.get(i).get().body()).contains("\"url\":\"/page/" + i + "\"");
        }
        // The browser leaves in the middle of an answer that never ends
        InputStream endless = http.send(request(3000, "/forever").build(), HttpResponse.BodyHandlers.ofInputStream()).body();
        assertThat(endless.read()).isEqualTo('x');
        endless.close();
        await().atMost(Duration.ofSeconds(20)).until(() -> helpers() == 0);
    }

    private void assertError(HttpRequest request, int status, String code) throws Exception {
        var answer = http.send(request, HttpResponse.BodyHandlers.discarding());
        assertThat(answer.statusCode()).isEqualTo(status);
        assertThat(answer.headers().firstValue("rj-error")).contains(code);
    }

    /** How many helper programs of tunnels are still running in the container. */
    private long helpers() {
        var processes = docker.topContainerCmd("rj-" + id).exec().getProcesses();
        return java.util.Arrays.stream(processes).filter(p -> String.join(" ", p).contains("/dev/tcp")).count();
    }

    private static String path(int programPort, UUID sandbox) {
        return "/v1/sandboxes/" + sandbox + "/ports/" + programPort;
    }

    private String path(int programPort) {
        return path(programPort, id);
    }

    private HttpRequest.Builder request(int programPort, String target) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path(programPort)))
                .header("Authorization", "Bearer " + SECRET).header("Rj-Target", target);
    }
}
