package dev.devassess.agent;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.exception.DockerException;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The WebSocket /v1/sandboxes/{id}/stream: terminals, file changes and test output. Only
 * stream-gateway connects here. The messages are described in design 05 §10.
 */
@Component
class StreamHandler extends AbstractWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(StreamHandler.class);
    private static final int MAX_TERMINALS = 4;

    private record Open(Stream stream, Map<Integer, Terminal> terminals) {
    }

    private final Map<String, Open> connections = new ConcurrentHashMap<>();
    private final DockerClient docker;
    private final Sandboxes sandboxes;
    private final StreamHub hub;
    private final WorkspaceWatcher watcher;
    private final VisibleTests tests;
    private final JsonMapper json;

    StreamHandler(@Qualifier("streamingDocker") DockerClient docker, Sandboxes sandboxes, StreamHub hub,
            WorkspaceWatcher watcher, VisibleTests tests, JsonMapper json) {
        this.docker = docker;
        this.sandboxes = sandboxes;
        this.hub = hub;
        this.watcher = watcher;
        this.tests = tests;
        this.json = json;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String[] path = session.getUri().getPath().split("/");   // "", v1, sandboxes, id, stream
        UUID sandbox;
        try {
            sandbox = UUID.fromString(path[3]);
        } catch (IllegalArgumentException e) {
            new Stream(session, null, json).close(CloseStatus.BAD_DATA);
            return;
        }
        Stream stream = new Stream(session, sandbox, json);
        if (!sandboxes.isRunning(sandbox)) {
            stream.close(Stream.SANDBOX_GONE);
            return;
        }
        connections.put(session.getId(), new Open(stream, new ConcurrentHashMap<>()));
        hub.add(stream);
        watcher.watch(sandbox);
        tests.replay(sandbox, stream);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Open open = connections.get(session.getId());
        if (open == null) {
            return;
        }
        JsonNode request;
        try {
            request = json.readTree(message.getPayload());
        } catch (JacksonException e) {
            error(open, "BAD_MESSAGE", "This is not JSON.");
            return;
        }
        int number = request.path("termId").asInt(0);
        if (number < 1 || number > MAX_TERMINALS) {
            error(open, "BAD_MESSAGE", "termId must be between 1 and " + MAX_TERMINALS + ".");
            return;
        }
        int columns = Math.clamp(request.path("cols").asInt(80), 10, 500);
        int rows = Math.clamp(request.path("rows").asInt(24), 3, 300);
        switch (request.path("type").asString("")) {
            case "term.open" -> openTerminal(open, number, columns, rows);
            case "term.resize" -> {
                Terminal terminal = open.terminals().get(number);
                if (terminal != null) {
                    terminal.resize(columns, rows);
                }
            }
            case "term.close" -> closeTerminal(open, number);
            default -> error(open, "BAD_MESSAGE", "Unknown type.");
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        Open open = connections.get(session.getId());
        ByteBuffer bytes = message.getPayload();
        if (open == null || bytes.remaining() < 4 || bytes.get() != 1) {
            return;
        }
        Terminal terminal = open.terminals().get((int) bytes.getShort());
        if (terminal != null) {
            byte[] typed = new byte[bytes.remaining()];
            bytes.get(typed);
            terminal.type(typed);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Open open = connections.remove(session.getId());
        if (open != null) {
            hub.remove(open.stream());
            open.terminals().values().forEach(Terminal::close);
        }
    }

    private void openTerminal(Open open, int number, int columns, int rows) {
        Stream stream = open.stream();
        Terminal old = open.terminals().remove(number);
        if (old != null) {
            old.close();
        }
        try {
            Terminal[] self = new Terminal[1];
            Terminal terminal = new Terminal(docker, stream.sandbox(), sandboxes.user(), stream, number, columns,
                    rows, code -> {
                        open.terminals().computeIfPresent(number, (n, current) -> current == self[0] ? null : current);
                        stream.send(Map.of("type", "term.exit", "termId", number, "code", code));
                    });
            self[0] = terminal;
            open.terminals().put(number, terminal);
        } catch (DockerException e) {
            log.warn("No terminal for sandbox {}: {}", stream.sandbox(), e.toString());
            error(open, "TERMINAL_FAILED", "The terminal could not be opened.");
        }
    }

    /** The user closed the tab, so the shell ends too. */
    private void closeTerminal(Open open, int number) {
        Terminal terminal = open.terminals().remove(number);
        if (terminal != null) {
            terminal.close();
        }
        sandboxes.execute(open.stream().sandbox(), "tmux", "kill-session", "-t", "=t" + number);
    }

    private static void error(Open open, String code, String text) {
        open.stream().send(Map.of("type", "error", "code", code, "message", text));
    }
}
