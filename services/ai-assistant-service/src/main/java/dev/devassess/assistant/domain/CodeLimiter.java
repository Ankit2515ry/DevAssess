package dev.devassess.assistant.domain;

/**
 * Cuts long code out of an answer while it arrives in small pieces. The prompt asks for short
 * examples, but a model does not always obey. This does.
 */
public class CodeLimiter {

    static final String CUT = "// The tutor gives only short examples here.\n";

    private final int maxLines;
    /** Of the whole answer, or many short pieces would be one long one. */
    private final int maxTotal;
    private final StringBuilder line = new StringBuilder();
    /** The beginning of the line was already given out. */
    private boolean passing;
    private boolean inCode;
    private boolean cut;
    private int lines;
    private int total;

    /** @param maxLines of one piece of code; 0 for no limit */
    public CodeLimiter(int maxLines) {
        this.maxLines = maxLines;
        this.maxTotal = 2 * maxLines;
    }

    /** @return what may be shown now */
    public String add(String text) {
        if (maxLines == 0) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (passing) {
                out.append(c);
                passing = c != '\n';
                continue;
            }
            line.append(c);
            if (c == '\n') {
                out.append(wholeLine());
            } else if (!inCode && !mayBeFence()) {
                out.append(line);   // normal text goes on word by word
                line.setLength(0);
                passing = true;
            }
        }
        return out.toString();
    }

    /** @return the rest, after the last piece */
    public String end() {
        String rest = line.isEmpty() ? "" : wholeLine();
        return inCode ? rest + (rest.isEmpty() || rest.endsWith("\n") ? "" : "\n") + "```" : rest;
    }

    private String wholeLine() {
        String whole = line.toString();
        line.setLength(0);
        String start = whole.strip();
        if (start.startsWith("```") || start.startsWith("~~~")) {
            inCode = !inCode;
            lines = 0;
            cut = false;
            return whole;
        }
        if (!inCode) {
            return whole;
        }
        if (!start.isEmpty()) {
            lines++;
            total++;
        }
        if (lines <= maxLines && total <= maxTotal) {
            return whole;
        }
        if (cut) {
            return "";
        }
        cut = true;
        return CUT;
    }

    private boolean mayBeFence() {
        String start = line.toString().stripLeading();
        return start.isEmpty() || start.startsWith("```") || start.startsWith("~~~")
                || "```".startsWith(start) || "~~~".startsWith(start);
    }
}
