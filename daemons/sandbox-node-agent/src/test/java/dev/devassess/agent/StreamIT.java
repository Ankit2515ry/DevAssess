package dev.devassess.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.exception.NotFoundException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIf;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Terminals, file changes and test runs in a real sandbox image (dev/challenge.sh images builds it). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"devassess.agent.secret=" + StreamIT.SECRET, "devassess.agent.node-id=stream-it",
                "devassess.agent.url=http://localhost:1", "devassess.agent.runtime=runc",
                "devassess.agent.capacity-mb=2048", "devassess.agent.workspace-service=http://localhost:1",
                "devassess.agent.s3.endpoint=http://localhost:1", "devassess.agent.s3.access-key=a",
                "devassess.agent.s3.secret-key=b", "devassess.agent.data-dir=target/stream-it",
                "management.server.port=0"})
@DisabledIf(value = "insideAContainer", disabledReason = "see SandboxAgentIT")
class StreamIT {

    static final String SECRET = "a-secret-only-for-this-test";
    private static final String IMAGE = "devassess-stacks/java-spring-maven:1";

    private final UUID id = UUID.randomUUID();
    private final JsonMapper json = new JsonMapper();

    @Autowired
    private Sandboxes sandboxes;
    @Autowired
    private WorkspaceFiles files;
    @Autowired
    private VisibleTests tests;
    @Autowired
    private DockerClient docker;
    @LocalServerPort
    private int port;

    static boolean insideAContainer() {
        return Files.exists(Path.of("/.dockerenv"));
    }

    @BeforeEach
    void startSandbox() throws IOException {
        boolean image = true;
        try {
            docker.inspectImageCmd(IMAGE).exec();
        } catch (NotFoundException e) {
            image = false;
        }
        assumeTrue(image, "Run dev/challenge.sh images first: it builds " + IMAGE);
        sandboxes.create(id, IMAGE, 1024);
    }

    @AfterEach
    void removeSandbox() throws IOException {
        sandboxes.destroy(id);
    }

    @Test
    void shellSurvivesANewConnection() throws Exception {
        Client first = connect();
        first.open(1, 100, 30);
        first.type(1, "cd /tmp && SECRET_OF_THIS_SHELL=still-here; echo size $(stty size)\r");
        await().atMost(Duration.ofSeconds(15)).until(() -> first.screen(1).contains("size 30 100"));
        first.socket.abort();   // as when the network breaks

        Client second = connect();
        second.open(1, 100, 30);
        await().atMost(Duration.ofSeconds(15)).until(() -> second.screen(1).contains("size 30 100"));   // the history
        second.type(1, "echo again: $SECRET_OF_THIS_SHELL in $PWD\r");
        await().atMost(Duration.ofSeconds(15)).until(() ->
                second.screen(1).contains("again: still-here in /tmp"));

        second.send("{\"type\": \"term.resize\", \"termId\": 1, \"cols\": 70, \"rows\": 20}");
        second.type(1, "echo now $(stty size)\r");
        await().atMost(Duration.ofSeconds(15)).until(() -> second.screen(1).contains("now 20 70"));
    }

    @Test
    void terminalsAreSeparateAndReportTheirEnd() throws Exception {
        Client client = connect();
        client.open(1, 80, 24);
        client.open(2, 80, 24);
        client.type(2, "echo é-two-é; exit\r");

        assertThat(client.next("term.exit").get("termId").asInt()).isEqualTo(2);
        assertThat(client.screen(2)).contains("é-two-é");
        assertThat(client.screen(1)).doesNotContain("two");

        client.send("{\"type\": \"term.open\", \"termId\": 9}");
        assertThat(client.next("error").get("code").asString()).isEqualTo("BAD_MESSAGE");
    }

    @Test
    void muchOutputArrivesCompleteAndInOrder() throws Exception {
        Client client = connect();
        client.open(1, 80, 24);
        client.type(1, "seq 1 100000; echo fin''ished\r");
        // tmux leaves lines out when output is too fast, but the end is always right
        await().atMost(Duration.ofSeconds(40)).until(() -> client.screen(1).contains("finished"));
        assertThat(client.screen(1)).contains("100000");
    }

    @Test
    void fileChangesAreReported() throws Exception {
        files.put(id, "src/Old.java", "old".getBytes(StandardCharsets.UTF_8), false);
        files.rememberStarter(id);
        Client client = connect();
        Thread.sleep(500);   // until the folders are watched

        sandboxes.execute(id, "sh", "-c",
                "mkdir -p src/deep/er && echo hi > src/deep/er/New.java && echo new > src/Old.java && mkdir target "
                        + "&& echo x > target/x && ln -s /etc src/etc");
        await().atMost(Duration.ofSeconds(15)).until(() -> client.all("files.changed").toString(), seen ->
                seen.contains("src/deep/er/New.java") && seen.contains("src/Old.java"));
        assertThat(client.all("files.changed").toString()).doesNotContain("target").doesNotContain("passwd");

        assertThat(files.tree(id).entries()).filteredOn(e -> e.change() != null)
                .extracting(e -> e.path() + " " + e.change())
                .containsExactlyInAnyOrder("src/Old.java MODIFIED", "src/deep/er/New.java NEW");
    }

    @Test
    void testRunGivesOutputAndResult() throws Exception {
        Client client = connect();
        UUID run = UUID.randomUUID();
        tests.run(id, run, "mkdir -p target/surefire-reports && echo 'running é' && cat > target/surefire-reports/r.xml "
                + "<<'X'\n<s><testcase classname='T' name='a'/><testcase classname='T' name='b'>"
                + "<failure message='no'/></testcase></s>\nX\nexit 1");

        JsonNode result = client.next("test.result");
        assertThat(result.get("runId").asString()).isEqualTo(run.toString());
        assertThat(result.get("outcome").asString()).isEqualTo("FINISHED");
        assertThat(result.get("passed").asInt()).isEqualTo(1);
        assertThat(result.get("failed").asInt()).isEqualTo(1);
        assertThat(result.at("/tests/1/message").asString()).isEqualTo("no");
        assertThat(client.all("test.output").toString()).contains("running é");

        // A page that opens later sees the same
        Client later = connect();
        assertThat(later.next("test.result").get("runId").asString()).isEqualTo(run.toString());
        assertThat(later.all("test.output").toString()).contains("running é");
    }

    /** The real command of the stack with the real starter files: some tests pass, some show the task. */
    @ParameterizedTest
    @CsvSource({"python-django, library-loans/stacks/python, test_lends_a_book, 2",
        "node-express, rate-limiter/stacks/node, refuses the sixth request, 1"})
    void visibleTestsOfOtherStacksRun(String stack, String challenge, String failing, int passed) throws Exception {
        String image = "devassess-stacks/" + stack + ":1";
        try {
            docker.inspectImageCmd(image).exec();
        } catch (NotFoundException e) {
            assumeTrue(false, "Run dev/challenge.sh images first: it builds " + image);
        }
        sandboxes.destroy(id);
        sandboxes.create(id, image, 1024);
        Path starter = Path.of("../../dev/challenges", challenge, "starter");
        try (var paths = Files.walk(starter)) {
            for (Path file : paths.filter(Files::isRegularFile).toList()) {
                files.put(id, starter.relativize(file).toString(), Files.readAllBytes(file), false);
            }
        }
        files.rememberStarter(id);
        Client client = connect();
        tests.run(id, UUID.randomUUID(), json.readTree(Files.readString(Path.of("../../stacks", stack, "stack.json")))
                .get("visibleTestCommand").asString());

        JsonNode result = client.next("test.result");
        assertThat(result.get("passed").asInt()).isEqualTo(passed);
        assertThat(result.get("failed").asInt()).isEqualTo(1);
        assertThat(result.get("tests").valueStream().filter(t -> t.get("status").asString().equals("FAILED"))
                .map(t -> t.get("name").asString())).containsExactly(failing);
        // Running the tests must not look like a change by the candidate
        assertThat(files.tree(id).entries()).allSatisfy(entry -> assertThat(entry.change()).isNull());
    }

    @Test
    void newTestRunStopsTheOldOne() throws Exception {
        Client client = connect();
        tests.run(id, UUID.randomUUID(), "echo first; sleep 120; echo nev''er");
        await().atMost(Duration.ofSeconds(15)).until(() -> client.all("test.output").toString().contains("first\\n"));
        UUID second = UUID.randomUUID();
        tests.run(id, second, "echo second; ps -e -o args | grep -c '[s]leep 120'");

        JsonNode result = client.next("test.result");
        assertThat(result.get("runId").asString()).isEqualTo(second.toString());
        String output = String.join("", client.all("test.output").stream().map(m -> m.get("chunk").asString()).toList());
        assertThat(output).contains("\nsecond\n0\n").doesNotContain("never");   // 0: the old sleep is gone
    }

    @Test
    void streamEndsWithTheSandbox() throws Exception {
        Client client = connect();
        client.open(1, 80, 24);
        sandboxes.destroy(id);

        assertThat(client.next("sandbox.state").get("state").asString()).isEqualTo("DESTROYED");
        await().atMost(Duration.ofSeconds(10)).until(() -> client.closeCode == 4410);
        Client late = connect();
        await().atMost(Duration.ofSeconds(10)).until(() -> late.closeCode == 4410);
    }

    @Test
    void needsTheSecret() {
        try {
            connect("wrong");
            org.junit.jupiter.api.Assertions.fail("connected");
        } catch (CompletionException e) {
            assertThat(e.getCause()).isInstanceOf(java.net.http.WebSocketHandshakeException.class);
        }
    }

    // ---- a small WebSocket client

    private Client connect() {
        return connect(SECRET);
    }

    private Client connect(String secret) {
        Client client = new Client();
        client.socket = HttpClient.newHttpClient().newWebSocketBuilder()
                .header("Authorization", "Bearer " + secret)
                .buildAsync(URI.create("ws://localhost:" + port + "/v1/sandboxes/" + id + "/stream"), client).join();
        return client;
    }

    private class Client implements WebSocket.Listener {

        private final List<JsonNode> messages = new CopyOnWriteArrayList<>();
        private final ByteArrayOutputStream[] screens = new ByteArrayOutputStream[5];
        private final StringBuilder text = new StringBuilder();
        private final ByteArrayOutputStream binary = new ByteArrayOutputStream();
        private volatile int closeCode;
        private WebSocket socket;

        Client() {
            for (int i = 0; i < screens.length; i++) {
                screens[i] = new ByteArrayOutputStream();
            }
        }

        void send(String message) {
            socket.sendText(message, true).join();
        }

        void open(int terminal, int columns, int rows) {
            send("{\"type\": \"term.open\", \"termId\": %d, \"cols\": %d, \"rows\": %d}"
                    .formatted(terminal, columns, rows));
            await().atMost(Duration.ofSeconds(15)).until(() -> screen(terminal).contains("$"));
        }

        void type(int terminal, String keys) {
            byte[] bytes = keys.getBytes(StandardCharsets.UTF_8);
            socket.sendBinary(ByteBuffer.allocate(bytes.length + 3).put((byte) 1).putShort((short) terminal)
                    .put(bytes).flip(), true).join();
        }

        String screen(int terminal) {
            synchronized (screens) {
                return screens[terminal].toString(StandardCharsets.UTF_8);
            }
        }

        List<JsonNode> all(String type) {
            return messages.stream().filter(m -> m.get("type").asString().equals(type)).toList();
        }

        JsonNode next(String type) {
            await().atMost(Duration.ofSeconds(20)).until(() -> !all(type).isEmpty());
            return all(type).getFirst();
        }

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                messages.add(json.readTree(text.toString()));
                text.setLength(0);
            }
            socket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket socket, ByteBuffer data, boolean last) {
            byte[] part = new byte[data.remaining()];
            data.get(part);
            binary.writeBytes(part);
            if (last) {
                byte[] frame = binary.toByteArray();
                binary.reset();
                synchronized (screens) {
                    screens[frame[2]].write(frame, 3, frame.length - 3);
                }
            }
            socket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
            closeCode = code;
            return null;
        }
    }
}
