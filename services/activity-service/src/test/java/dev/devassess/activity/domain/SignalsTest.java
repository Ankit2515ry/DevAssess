package dev.devassess.activity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import dev.devassess.platform.events.ActivityRecordedV1.Event;
import dev.devassess.platform.events.ActivityRecordedV1.Op;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SignalsTest {

    private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");
    private static final String LONG = "int x = 1;\n".repeat(60);

    @Test
    void aLongTextFromTheClipboardIsASignal() {
        assertThat(signals(snapshot(0, "A.java", "class A {}"), edit(10, "A.java", true, new Op(9, 0, LONG))))
                .containsExactly(new Signal(Signal.Type.LARGE_PASTE, at(10), "A.java", LONG.length()));
        assertThat(signals(snapshot(0, "A.java", "class A {}"), edit(10, "A.java", false, new Op(9, 0, LONG))))
                .extracting(Signal::type).containsExactly(Signal.Type.SUDDEN_TEXT);
        assertThat(signals(snapshot(0, "A.java", "class A {}"), edit(10, "A.java", true, new Op(9, 0, "short"))))
                .isEmpty();
    }

    @Test
    void movingOwnCodeIsNoSignal() {
        // Cut from one file and paste it into another
        assertThat(signals(snapshot(0, "A.java", "a" + LONG), snapshot(1, "B.java", ""),
                edit(10, "A.java", false, new Op(1, LONG.length(), "")), edit(12, "B.java", true, new Op(0, 0, LONG))))
                .isEmpty();
        // Copy from a file that is open
        assertThat(signals(snapshot(0, "A.java", "a" + LONG), snapshot(1, "B.java", ""),
                edit(12, "B.java", true, new Op(0, 0, LONG)))).isEmpty();
    }

    @Test
    void aFileThatGrowsOutsideOfTheEditorIsASignal() {
        assertThat(signals(snapshot(0, "A.java", "a"), snapshot(10, "A.java", LONG)))
                .containsExactly(new Signal(Signal.Type.CHANGED_OUTSIDE, at(10), "A.java", LONG.length() - 1));
        // Opened for the first time: it belongs to the project
        assertThat(signals(snapshot(0, "A.java", LONG))).isEmpty();
        // Deleted in the editor and brought back in the terminal
        assertThat(signals(snapshot(0, "A.java", LONG), edit(5, "A.java", false, new Op(0, LONG.length(), "")),
                snapshot(10, "A.java", LONG))).isEmpty();
    }

    @Test
    void longAbsencesAndGaps() {
        assertThat(signals(event(10, "HIDDEN"), event(69, "VISIBLE"), event(100, "HIDDEN"), event(160, "VISIBLE"),
                new Event(at(200), "GAP", null, null, null, false, Map.of("seconds", "30")),
                event(1000, "HIDDEN")))
                .containsExactly(new Signal(Signal.Type.AWAY, at(100), null, 60),
                        new Signal(Signal.Type.GAP, at(200), null, 30),
                        new Signal(Signal.Type.AWAY, at(1000), null, 2600));   // until the end
    }

    @Test
    void severalChangesReferToTheSameText() {
        assertThat(Signals.apply("one two three", List.of(new Op(0, 3, "1"), new Op(8, 5, "3")))).isEqualTo("1 two 3");
        assertThat(Signals.apply("abc", List.of(new Op(2, 5, "x")))).isEqualTo("abc");   // does not fit: nothing breaks
    }

    private static List<Signal> signals(Event... events) {
        return Signals.in(List.of(events), at(3600));
    }

    private static Instant at(int second) {
        return START.plusSeconds(second);
    }

    private static Event event(int second, String type) {
        return new Event(at(second), type, null, null, null, false, null);
    }

    private static Event snapshot(int second, String path, String text) {
        return new Event(at(second), "SNAPSHOT", path, text, null, false, null);
    }

    private static Event edit(int second, String path, boolean pasted, Op... ops) {
        return new Event(at(second), "EDIT", path, null, List.of(ops), pasted, null);
    }
}
