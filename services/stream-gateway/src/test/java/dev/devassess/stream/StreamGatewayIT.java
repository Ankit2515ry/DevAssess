package dev.devassess.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.devassess.platform.events.Topics;
import dev.devassess.platform.test.KafkaTestContainer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.testcontainers.containers.GenericContainer;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

/** The real gateway and a real Valkey, with a fake node agent that sends every message back. */
@Import(StreamGatewayIT.Recorded.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"management.server.port=0", "devassess.stream.allowed-origin=http://app.test",
                "devassess.stream.agent-secret=a-secret-only-for-this-test", "devassess.stream.auth-timeout=1s",
                "devassess.stream.idle-timeout=3s"})
class StreamGatewayIT implements KafkaTestContainer {

    static class Recorded {

        final List<String> messages = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = Topics.ACTIVITY_EVENTS, groupId = "test")
        void on(String message) {
            messages.add(message);
        }
    }


    @ServiceConnection(name = "redis")
    static final GenericContainer<?> VALKEY = new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);

    private static final List<String> AGENT_SAW = new CopyOnWriteArrayList<>();
    private static final DisposableServer AGENT;

    static {
        VALKEY.start();
        AGENT = HttpServer.create().port(0).route(routes -> routes.get("/v1/sandboxes/{id}/stream", (request, response) -> {
            AGENT_SAW.add("open " + request.param("id") + " " + request.requestHeaders().get("Authorization"));
            return response.sendWebsocket((in, out) -> out.sendObject(in.receiveFrames().<Object>concatMap(frame -> {
                if (frame instanceof io.netty.handler.codec.http.websocketx.TextWebSocketFrame text) {
                    AGENT_SAW.add(text.text());
                    if (text.text().contains("term.close")) {   // here it means: the sandbox is gone
                        return Flux.just(new io.netty.handler.codec.http.websocketx.CloseWebSocketFrame(4410, "gone"));
                    }
                }
                if (frame instanceof io.netty.handler.codec.http.websocketx.TextWebSocketFrame text
                        && text.text().contains("77")) {
                    return Flux.range(0, 2).map(i -> new io.netty.handler.codec.http.websocketx.TextWebSocketFrame(
                            "{\"type\":\"test.result\",\"runId\":\"r1\",\"outcome\":\"FINISHED\",\"passed\":7,\"failed\":2}"));
                }
                return Mono.just(frame.retain());
            })));
        })).bindNow();
    }

    private final UUID sandbox = UUID.randomUUID();

    @Autowired
    private Recorded recorded;
    @Autowired
    private StringRedisTemplate redis;
    @LocalServerPort
    private int port;

    @AfterAll
    static void stop() {
        AGENT.disposeNow();
    }

    @Test
    void passesMessagesOnInBothDirections() {
        Client client = connect();
        client.send(auth(ticket()));
        await().until(() -> client.seen().contains("\"ready\""));
        assertThat(AGENT_SAW).contains("open " + sandbox + " Bearer a-secret-only-for-this-test");

        client.send("{\"type\":\"term.open\",\"termId\":1}");
        client.socket.sendBinary(ByteBuffer.wrap(new byte[] {1, 0, 1, 65, -1}), true).join();
        await().until(() -> client.seen().contains("term.open") && client.seen().contains("01000141ff"));

        client.send("{\"type\":\"ping\",\"ts\":42}");
        await().until(() -> client.seen().contains("\"pong\"") && client.seen().contains("42"));
        client.send("{\"type\":\"something.else\"}");
        client.send("not json");
        client.send("{\"type\":\"term.resize\",\"termId\":1}");
        await().until(() -> client.seen().contains("term.resize"));
        assertThat(AGENT_SAW).noneMatch(m -> m.contains("something.else") || m.contains("not json")
                || m.contains("ping"));
    }

    @Test
    void ticketWorksOnlyOnce() {
        String ticket = ticket();
        Client first = connect();
        first.send(auth(ticket));
        await().until(() -> first.seen().contains("ready"));

        assertThat(closeCodeAfter(auth(ticket))).isEqualTo(4401);
        assertThat(closeCodeAfter(auth("unknown-ticket-unknown-ticket"))).isEqualTo(4401);
        assertThat(closeCodeAfter("{\"type\":\"term.open\",\"termId\":1}")).isEqualTo(4401);
        assertThat(closeCodeAfter("no json")).isEqualTo(4401);
    }

    @Test
    void silentConnectionsAreClosed() {
        Client noTicket = connect();
        await().atMost(Duration.ofSeconds(5)).until(() -> noTicket.closeCode == 4408);

        Client idle = connect();
        idle.send(auth(ticket()));
        await().atMost(Duration.ofSeconds(8)).until(() -> idle.closeCode == 4408);
    }

    @Test
    void reasonOfTheAgentReachesTheBrowser() {
        Client client = connect();
        client.send(auth(ticket()));
        client.send("{\"type\":\"term.close\",\"termId\":1}");
        await().until(() -> client.closeCode == 4410);

        redis.opsForHash().put("route:sbx:" + sandbox, "agentUrl", "http://localhost:1");
        assertThat(closeCodeAfter(auth(ticketOnly()))).isEqualTo(4503);
    }

    @Test
    void newTabTakesOver() {
        UUID session = UUID.randomUUID();
        Client first = connect();
        first.send(auth(ticket(session)));
        await().until(() -> first.seen().contains("ready"));
        Client other = connect();
        other.send(auth(ticket(UUID.randomUUID())));   // another session changes nothing
        await().during(Duration.ofSeconds(4)).atMost(Duration.ofSeconds(6)).until(() -> {
            ping(first, other);   // silent connections are closed
            return first.closeCode == 0;
        });

        Client second = connect();
        second.send(auth(ticket(session)));
        await().atMost(Duration.ofSeconds(6)).until(() -> {
            ping(second, other);
            return first.closeCode != 0;
        });
        assertThat(first.closeCode).isEqualTo(4409);
        assertThat(second.seen()).contains("ready");
        assertThat(second.closeCode).isZero();
        assertThat(other.closeCode).isZero();
    }

    @Test
    void commandsAndTestsOfRecordedSessionsAreRecorded() {
        UUID practice = UUID.randomUUID();
        Client quiet = connect();
        quiet.send(auth(ticket(practice)));
        quiet.socket.sendBinary(ByteBuffer.wrap(new byte[] {1, 0, 1, 'l', 's', '\r'}), true).join();

        UUID session = UUID.randomUUID();
        String ticket = ticket(session);
        redis.opsForValue().set("ws:ticket:" + ticket, """
                {"userId": "%s", "sessionId": "%s", "sandboxId": "%s", "recorded": true}
                """.formatted(UUID.randomUUID(), session, sandbox));
        Client client = connect();
        client.send(auth(ticket));
        client.socket.sendBinary(ByteBuffer.wrap(new byte[] {1, 0, 2, 'l', 's', '\r'}), true).join();
        await().until(() -> recorded.messages.stream().anyMatch(m -> m.contains(session.toString())
                && m.contains("\"text\":\"ls\"") && m.contains("\"terminal\":\"2\"")));
        client.send("{\"type\":\"term.open\",\"termId\":77}");   // the fake agent sends a test result, twice
        await().until(() -> recorded.messages.stream().filter(m -> m.contains("\"passed\":\"7\"")).count() == 2);
        assertThat(recorded.messages.stream().filter(m -> m.contains("\"passed\":\"7\""))
                .map(m -> m.replaceAll(".*\"eventId\":\"([^\"]+)\".*", "$1")).distinct()).hasSize(1);
        assertThat(quiet.seen()).contains("010001");
        assertThat(recorded.messages).noneMatch(m -> m.contains(practice.toString()));
    }

    @Test
    void otherWebsitesCannotConnect() {
        for (String origin : new String[] {"http://evil.test", null}) {
            try {
                connect(origin);
                org.junit.jupiter.api.Assertions.fail("connected from " + origin);
            } catch (CompletionException e) {
                assertThat(e.getCause()).isInstanceOfSatisfying(java.net.http.WebSocketHandshakeException.class,
                        refused -> assertThat(refused.getResponse().statusCode()).isEqualTo(403));
            }
        }
    }

    // ---- helpers

    private static void ping(Client... clients) {
        for (Client client : clients) {
            if (client.closeCode == 0) {
                client.send("{\"type\":\"ping\",\"ts\":1}");
            }
        }
    }

    private String ticket() {
        redis.opsForHash().putAll("route:sbx:" + sandbox, Map.of("agentUrl", "http://localhost:" + AGENT.port()));
        return ticketOnly();
    }

    private String ticket(UUID session) {
        redis.opsForHash().putAll("route:sbx:" + sandbox, Map.of("agentUrl", "http://localhost:" + AGENT.port()));
        return ticketOnly(session);
    }

    private String ticketOnly() {
        return ticketOnly(UUID.randomUUID());
    }

    private String ticketOnly(UUID session) {
        String ticket = UUID.randomUUID().toString();
        redis.opsForValue().set("ws:ticket:" + ticket, """
                {"userId": "%s", "sessionId": "%s", "sandboxId": "%s"}
                """.formatted(UUID.randomUUID(), session, sandbox), Duration.ofSeconds(30));
        return ticket;
    }

    private static String auth(String ticket) {
        return "{\"type\":\"auth\",\"ticket\":\"" + ticket + "\"}";
    }

    private int closeCodeAfter(String message) {
        Client client = connect();
        client.send(message);
        await().until(() -> client.closeCode != 0);
        return client.closeCode;
    }

    private Client connect() {
        return connect("http://app.test");
    }

    private Client connect(String origin) {
        Client client = new Client();
        var builder = HttpClient.newHttpClient().newWebSocketBuilder();
        if (origin != null) {
            builder.header("Origin", origin);
        }
        client.socket = builder.buildAsync(URI.create("ws://localhost:" + port + "/v1/stream"), client).join();
        return client;
    }

    private static class Client implements WebSocket.Listener {

        private final StringBuffer seen = new StringBuffer();
        private volatile int closeCode;
        private WebSocket socket;

        String seen() {
            return seen.toString();
        }

        void send(String message) {
            socket.sendText(message, true).join();
        }

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            seen.append(data);
            socket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket socket, ByteBuffer data, boolean last) {
            byte[] bytes = new byte[data.remaining()];
            data.get(bytes);
            seen.append(HexFormat.of().formatHex(bytes));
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
