package dev.devassess.assistant.domain;

/**
 * Puts text that we do not trust (files, the task) into the prompt (design 06 §9). The text is escaped
 * like XML, so a file that contains {@code </data>} cannot close the box it is in and pretend to be
 * our instructions.
 */
public final class PromptText {

    /** Tells the model how to read the escaped text. Part of every prompt. */
    public static final String RULE = "Inside <data> and <task>, &lt; means <, &gt; means > and &amp; means &. "
            + "Write the normal characters in your answer.";

    private PromptText() {
    }

    /** {@code &} first: otherwise the {@code &} of a new {@code &lt;} would be escaped again. */
    public static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** @param tag our own name, never text from outside */
    public static String wrap(String tag, String text) {
        return "<" + tag + ">\n" + escape(text) + "\n</" + tag + ">";
    }
}
