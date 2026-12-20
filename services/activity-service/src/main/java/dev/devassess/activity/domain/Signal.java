package dev.devassess.activity.domain;

import java.time.Instant;

/**
 * Something that a person may want to look at. Never a verdict: pasting your own code or reading
 * documentation in another tab is normal.
 *
 * @param path the file, or null
 * @param amount characters, or seconds for AWAY and GAP
 */
public record Signal(Type type, Instant at, String path, long amount) {

    public enum Type {
        /** A long text came from the clipboard, and it was not in the session before. */
        LARGE_PASTE,
        /** A long text appeared at once without the clipboard, for example through another program. */
        SUDDEN_TEXT,
        /** A file became much longer outside of the editor, for example in the terminal. */
        CHANGED_OUTSIDE,
        /** The page was not visible for a long time. */
        AWAY,
        /** Some of the recording is missing, for example because the network was gone. */
        GAP
    }
}
