package dev.devassess.platform.events;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Some things that happened in a recorded session, in the order in which they happened. The id of
 * the event is the id of the batch, so a batch that arrives twice is stored once.
 *
 * @param source EDITOR (the browser), STREAM (what stream-gateway saw) or TUTOR
 */
public record ActivityRecordedV1(UUID sessionId, String source, List<Event> events) {

    /**
     * @param type SNAPSHOT, EDIT, CLOSE, HIDDEN, VISIBLE, GAP, TERMINAL, TESTS or AI_EXCHANGE
     * @param path the file, for the first three types
     * @param text the whole file for SNAPSHOT; null if it is too large. The line for TERMINAL, the question for AI_EXCHANGE
     * @param ops the changes of an EDIT, all against the text before it
     * @param pasted the EDIT came from the clipboard
     * @param data more details, such as the number of passed tests
     */
    public record Event(Instant at, String type, String path, String text, List<Op> ops, boolean pasted,
            Map<String, String> data) {
    }

    /** Replaces len characters at the position from. */
    public record Op(int from, int len, String text) {
    }
}
