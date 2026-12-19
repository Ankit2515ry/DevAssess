package dev.devassess.agent;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import tools.jackson.databind.json.JsonMapper;

/**
 * One open connection to a sandbox. Several threads may send at the same time. A receiver that is
 * more than 5 seconds or 2 MB behind is disconnected: it can connect again, and tmux then draws the
 * screen again, so nothing is lost (design 03 §9).
 */
class Stream {

    static final CloseStatus SANDBOX_GONE = new CloseStatus(4410, "The sandbox is gone");

    private final WebSocketSession session;
    private final UUID sandbox;
    private final JsonMapper json;

    Stream(WebSocketSession session, UUID sandbox, JsonMapper json) {
        this.session = new ConcurrentWebSocketSessionDecorator(session, 5_000, 2 * 1024 * 1024);
        this.sandbox = sandbox;
        this.json = json;
    }

    UUID sandbox() {
        return sandbox;
    }

    void send(Map<String, ?> message) {
        send(new TextMessage(json.writeValueAsString(message)));
    }

    /** Terminal bytes: 1 byte channel, 2 bytes terminal number, then the output (design 05 §10). */
    void sendOutput(int terminal, byte[] bytes, int length) {
        byte[] frame = new byte[length + 3];
        frame[0] = 1;
        frame[1] = (byte) (terminal >> 8);
        frame[2] = (byte) terminal;
        System.arraycopy(bytes, 0, frame, 3, length);
        send(new BinaryMessage(frame));
    }

    private void send(WebSocketMessage<?> message) {
        try {
            session.sendMessage(message);
        } catch (IOException | RuntimeException e) {
            close(CloseStatus.SESSION_NOT_RELIABLE);   // gone or too slow
        }
    }

    void close(CloseStatus status) {
        try {
            session.close(status);
        } catch (IOException | RuntimeException e) {
            // it is closed already
        }
    }
}
