package dev.devassess.stream;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts the keys that somebody types into a terminal together to lines. We see only the keys, not
 * the screen, so this is a good guess: after "arrow up" the shell shows an older command, and we
 * only know that the key was pressed. Such keys become a small sign.
 *
 * <p>One object per connection, and the messages of a connection come one after the other.
 */
class CommandLines {

    static final int MAX_BYTES = 2000;

    /** TEXT: the browser answers a question of a program, for example about its colors. Nobody typed that. */
    private enum Escape { NONE, STARTED, SEQUENCE, TEXT }

    private static final class Line {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Escape escape = Escape.NONE;
    }

    private final Map<Integer, Line> lines = new HashMap<>();

    /** @param frame 1 byte channel, 2 bytes terminal number, then the input. @return the finished lines */
    List<String> typed(byte[] frame) {
        if (frame.length < 4) {
            return List.of();
        }
        Line line = lines.computeIfAbsent(terminal(frame), number -> new Line());
        List<String> finished = new ArrayList<>();
        for (int i = 3; i < frame.length; i++) {
            key(line, frame[i] & 0xff, finished);
        }
        return finished;
    }

    static int terminal(byte[] frame) {
        return (frame[1] & 0xff) << 8 | frame[2] & 0xff;
    }

    private static void key(Line line, int key, List<String> finished) {
        if (line.escape == Escape.STARTED) {   // ESC [ or ESC O begin a sequence; ESC x is Alt + x
            line.escape = switch (key) {
                case '[', 'O' -> Escape.SEQUENCE;
                case ']', 'P', '_', '^' -> Escape.TEXT;
                default -> Escape.NONE;
            };
            return;
        }
        if (line.escape == Escape.TEXT) {   // it ends with BEL, or with ESC and a backslash
            line.escape = key == 0x07 ? Escape.NONE : key == 0x1b ? Escape.STARTED : Escape.TEXT;
            return;
        }
        if (line.escape == Escape.SEQUENCE) {
            if (key >= 0x40 && key <= 0x7e) {   // the last byte of the sequence
                line.escape = Escape.NONE;
                if (key == 'A' || key == 'B') {
                    append(line, key == 'A' ? "↑" : "↓");
                }
            }
            return;
        }
        switch (key) {
            case 0x1b -> line.escape = Escape.STARTED;
            case '\r', '\n' -> {
                String text = line.bytes.toString(StandardCharsets.UTF_8).strip();
                line.bytes.reset();
                if (!text.isEmpty()) {
                    finished.add(text);
                }
            }
            case '\t' -> append(line, "⇥");
            case 0x7f, 0x08 -> keep(line, withoutLastCharacter(line.bytes.toString(StandardCharsets.UTF_8)));
            case 0x17 -> keep(line, line.bytes.toString(StandardCharsets.UTF_8).replaceFirst("\\S*\\s*$", ""));
            case 0x03, 0x15 -> line.bytes.reset();   // Ctrl+C and Ctrl+U
            default -> {
                if (key >= 0x20 && line.bytes.size() < MAX_BYTES) {
                    line.bytes.write(key);
                }
            }
        }
    }

    private static void append(Line line, String sign) {
        if (line.bytes.size() < MAX_BYTES) {
            line.bytes.writeBytes(sign.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void keep(Line line, String text) {
        line.bytes.reset();
        line.bytes.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String withoutLastCharacter(String text) {
        return text.isEmpty() ? text : text.substring(0, text.offsetByCodePoints(text.length(), -1));
    }
}
