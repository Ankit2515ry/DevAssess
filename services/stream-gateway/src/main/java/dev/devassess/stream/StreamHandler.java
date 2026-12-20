package dev.devassess.stream;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.CloseStatus;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import org.springframework.web.reactive.socket.client.WebSocketClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.util.concurrent.Queues;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Connects one browser with one sandbox. The first message must be a ticket; after that, messages
 * are passed on in both directions (design 05 §10).
 *
 * <p>The code is reactive: instead of one waiting thread per connection, it describes what should
 * happen when a message arrives. A few threads then serve thousands of connections.
 */
@Component
class StreamHandler implements WebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(StreamHandler.class);
    private static final Set<String> FOR_THE_AGENT = Set.of("term.open", "term.resize", "term.close");

    private static final int QUEUE_SIZE = 1024;

    static final CloseStatus BAD_TICKET = new CloseStatus(4401, "The ticket is not valid");
    static final CloseStatus TOO_SLOW = new CloseStatus(4408, "No message for too long");
    static final CloseStatus TAKEN_OVER = new CloseStatus(4409, "The session was opened in another tab");
    static final CloseStatus UNAVAILABLE = new CloseStatus(4503, "The sandbox cannot be reached");

    /** A copy of a message. The original memory belongs to the connection and is used again. */
    private record Message(boolean text, byte[] bytes) {

        static Message of(WebSocketMessage message) {
            byte[] bytes = new byte[message.getPayload().readableByteCount()];
            message.getPayload().read(bytes);
            return new Message(message.getType() == WebSocketMessage.Type.TEXT, bytes);
        }

        WebSocketMessage in(WebSocketSession session) {
            return text ? session.textMessage(new String(bytes, java.nio.charset.StandardCharsets.UTF_8))
                    : session.binaryMessage(factory -> factory.wrap(bytes));
        }
    }

    private final Tickets tickets;
    private final Owners owners;
    private final WebSocketClient agents;
    private final StreamProperties properties;
    private final JsonMapper json;
    private final ActivityRecorder recorder;

    StreamHandler(Tickets tickets, Owners owners, WebSocketClient agents, StreamProperties properties,
            JsonMapper json, ActivityRecorder recorder) {
        this.recorder = recorder;
        this.owners = owners;
        this.tickets = tickets;
        this.agents = agents;
        this.properties = properties;
        this.json = json;
    }

    /**
     * The order matters in both methods below: first close the connection with a code, then let the
     * stream end. When the stream ends first, the connection closes without a code, and the browser
     * would not know why.
     */
    @Override
    public Mono<Void> handle(WebSocketSession browser) {
        AtomicBoolean signedIn = new AtomicBoolean();
        AtomicLong lastMessage = new AtomicLong(System.nanoTime());
        Flux<Message> messages = browser.receive()
                .filter(StreamHandler::isData)
                .map(Message::of)
                .doOnNext(message -> lastMessage.set(System.nanoTime()));

        Mono<Void> stream = messages.switchOnFirst((first, all) -> {
            if (!first.hasValue()) {
                return Flux.<Void>empty();   // gone without a word
            }
            return tickets.redeem(ticket(first.get())).map(Optional::of).defaultIfEmpty(Optional.empty())
                    .flatMap(target -> {
                        if (target.isEmpty()) {
                            return browser.close(BAD_TICKET);
                        }
                        signedIn.set(true);
                        UUID session = target.get().ticket().sessionId();
                        String connection = UUID.randomUUID().toString();
                        Mono<Void> takenOver = owners.lost(session, connection)
                                .then(Mono.defer(() -> browser.close(TAKEN_OVER)));
                        return owners.claim(session, connection).then(Mono.firstWithSignal(
                                connect(browser, all.skip(1), target.get()), takenOver));
                    })
                    .onErrorResume(e -> {
                        log.warn("Stream ended with an error: {}", e.toString());
                        return browser.close(UNAVAILABLE);
                    })
                    .flux();
        }).then();

        Mono<Void> watchdog = Flux.interval(Duration.ofSeconds(1))
                .filter(tick -> System.nanoTime() - lastMessage.get()
                        > (signedIn.get() ? properties.idleTimeout() : properties.authTimeout()).toNanos())
                .next()
                .flatMap(tick -> browser.close(TOO_SLOW));
        return Mono.firstWithSignal(stream, watchdog);
    }

    private Mono<Void> connect(WebSocketSession browser, Flux<Message> fromBrowser, Tickets.Target target) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(properties.agentSecret());
        UUID recorded = Boolean.TRUE.equals(target.ticket().recorded()) ? target.ticket().sessionId() : null;
        CommandLines commands = new CommandLines();
        Sinks.Many<Message> answers = Sinks.many().unicast().onBackpressureBuffer();

        return agents.execute(target.agent(), headers, agent -> {
            answers.tryEmitNext(text(Map.of("type", "ready", "sessionId", target.ticket().sessionId(),
                    "sandboxState", "READY", "serverTime", Instant.now())));
            // A queue between the two connections: when the agent closes, it stops reading the queue.
            // Without the queue it would stop the browser's messages, and that closes the browser's
            // connection before the reason can be sent.
            Sinks.Many<Message> queue = Sinks.many().unicast()
                    .onBackpressureBuffer(Queues.<Message>get(QUEUE_SIZE).get());
            Mono<Void> browserLeft = fromBrowser.filter(message -> forAgent(message, answers))
                    .doOnNext(message -> {
                        if (recorded != null && !message.text()) {
                            commands.typed(message.bytes()).forEach(line -> recorder.command(recorded,
                                    CommandLines.terminal(message.bytes()), line));
                        }
                        if (queue.tryEmitNext(message) == Sinks.EmitResult.FAIL_OVERFLOW) {
                            throw new IllegalStateException("The agent does not read its messages");
                        }
                    }).then();
            Mono<Void> toAgent = agent.send(queue.asFlux().map(message -> message.in(agent)))
                    .onErrorComplete().then(Mono.never());   // the end of the connection is seen below
            Flux<Message> fromAgent = agent.receive().filter(StreamHandler::isData).map(Message::of)
                    .doOnNext(message -> recordTests(recorded, message))
                    .doOnTerminate(answers::tryEmitComplete);
            Mono<Void> toBrowser = browser.send(Flux.merge(answers.asFlux(), fromAgent)
                            .map(message -> message.in(browser)))
                    .then(agent.closeStatus().timeout(Duration.ofSeconds(1), Mono.empty())
                            .defaultIfEmpty(UNAVAILABLE))
                    .flatMap(status -> browser.close(allowed(status)));
            return Mono.firstWithSignal(browserLeft, toBrowser, toAgent);   // whoever ends first ends the others
        });
    }

    private void recordTests(UUID session, Message message) {
        // Output of a build comes often and can be long, so look at the text before parsing it
        if (session != null && message.text()
                && new String(message.bytes(), java.nio.charset.StandardCharsets.UTF_8).contains("\"test.result\"")) {
            JsonNode result = parse(message);
            if (result.path("type").asString("").equals("test.result")) {
                recorder.tests(session, result);
            }
        }
    }

    private static boolean isData(WebSocketMessage message) {
        return message.getType() == WebSocketMessage.Type.TEXT || message.getType() == WebSocketMessage.Type.BINARY;
    }

    /** Codes such as 1006 only describe what happened. Nobody may send them. */
    private static CloseStatus allowed(CloseStatus status) {
        return status.getCode() >= 4000 || status.getCode() == CloseStatus.NORMAL.getCode() ? status : UNAVAILABLE;
    }

    /** Answers a ping here, and lets only known messages through. */
    private boolean forAgent(Message message, Sinks.Many<Message> answers) {
        if (!message.text()) {
            return true;
        }
        JsonNode request = parse(message);
        String type = request.path("type").asString("");
        if (type.equals("ping")) {
            answers.emitNext(text(Map.of("type", "pong", "ts", request.path("ts").asLong(0))),
                    Sinks.EmitFailureHandler.busyLooping(Duration.ofMillis(100)));
        }
        return FOR_THE_AGENT.contains(type);
    }

    private String ticket(Message first) {
        JsonNode request = first.text() ? parse(first) : json.createObjectNode();
        return request.path("type").asString("").equals("auth") ? request.path("ticket").asString("") : "";
    }

    private JsonNode parse(Message message) {
        try {
            return json.readTree(message.bytes());
        } catch (JacksonException e) {
            return json.createObjectNode();
        }
    }

    private Message text(Map<String, ?> content) {
        return new Message(true, json.writeValueAsBytes(content));
    }
}
