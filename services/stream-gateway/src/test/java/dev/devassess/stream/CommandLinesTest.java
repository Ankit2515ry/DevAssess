package dev.devassess.stream;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class CommandLinesTest {

    private final CommandLines lines = new CommandLines();

    @Test
    void enterEndsALineAndTerminalsAreSeparate() {
        assertThat(type(1, "mvn -o")).isEmpty();
        assertThat(type(2, "ls\r")).containsExactly("ls");
        assertThat(type(1, " test\r\r  \rgit status\r")).containsExactly("mvn -o test", "git status");
    }

    @Test
    void correctionsAreApplied() {
        assertThat(type(1, "lss\u007f -a\r")).containsExactly("ls -a");
        assertThat(type(1, "secret\u0003pwd\r")).containsExactly("pwd");
        assertThat(type(1, "wrong\u0015right\r")).containsExactly("right");
        assertThat(type(1, "echo one two\u0017three\r")).containsExactly("echo one three");
        assertThat(type(1, "é\u007f\u007fx\r")).containsExactly("x");
    }

    @Test
    void specialKeysBecomeSigns() {
        assertThat(type(1, "\u001b[A\r")).containsExactly("↑");
        assertThat(type(1, "cd sr\t\r")).containsExactly("cd sr⇥");
        assertThat(type(1, "ab\u001b[D\u001b[1;5Cc\u001bb\r")).containsExactly("abc");
        assertThat(type(1, "\u001b[200~pasted one\rpasted two\u001b[201~\r")).containsExactly("pasted one", "pasted two");
    }

    @Test
    void splitBytesAndLongInput() {
        byte[] e = "é\r".getBytes(StandardCharsets.UTF_8);
        assertThat(lines.typed(new byte[] {1, 0, 1, e[0]})).isEmpty();
        assertThat(lines.typed(new byte[] {1, 0, 1, e[1], e[2]})).containsExactly("é");
        assertThat(type(1, "x".repeat(5000) + "\r").getFirst()).hasSize(CommandLines.MAX_BYTES);
        assertThat(lines.typed(new byte[] {1, 0})).isEmpty();
    }

    private List<String> type(int terminal, String keys) {
        byte[] text = keys.getBytes(StandardCharsets.UTF_8);
        byte[] frame = new byte[text.length + 3];
        frame[0] = 1;
        frame[2] = (byte) terminal;
        System.arraycopy(text, 0, frame, 3, text.length);
        return lines.typed(frame);
    }

    @Test
    void answersOfTheBrowserAreNoCommands() {
        // xterm.js tells its colors when a program asks, with BEL or with ESC \ at the end
        assertThat(type(1, "\u001b]10;rgb:1c1c/2424/3030\u001b\\\u001b]11;rgb:ffff/ffff/ffff\u0007ls\r"))
                .containsExactly("ls");
    }
}
