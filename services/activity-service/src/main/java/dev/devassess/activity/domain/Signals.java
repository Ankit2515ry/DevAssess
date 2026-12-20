package dev.devassess.activity.domain;

import dev.devassess.platform.events.ActivityRecordedV1.Event;
import dev.devassess.platform.events.ActivityRecordedV1.Op;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays a recording and looks for unusual moments (design 06 §12). It knows the text of every open
 * file at each moment, so it can see that a pasted text is only moved inside the project.
 */
public final class Signals {

    static final int LARGE_TEXT = 500;
    static final Duration LONG_ABSENCE = Duration.ofSeconds(60);
    private static final int REMEMBERED = 50;

    private final List<Signal> found = new ArrayList<>();
    private final Map<String, String> files = new HashMap<>();
    private final Deque<String> removed = new ArrayDeque<>();
    private Instant hiddenSince;

    private Signals() {
    }

    /** @param events in the order in which they happened. @param end of the session, or now */
    public static List<Signal> in(List<Event> events, Instant end) {
        Signals signals = new Signals();
        events.forEach(signals::play);
        signals.visible(end);
        signals.found.sort(Comparator.comparing(Signal::at));
        return List.copyOf(signals.found);
    }

    private void play(Event event) {
        switch (event.type()) {
            case "SNAPSHOT" -> snapshot(event);
            case "EDIT" -> edit(event);
            case "HIDDEN" -> hiddenSince = hiddenSince == null ? event.at() : hiddenSince;
            case "VISIBLE" -> visible(event.at());
            case "GAP" -> found.add(new Signal(Signal.Type.GAP, event.at(), null, seconds(event)));
            default -> { }
        }
    }

    private void visible(Instant at) {
        if (hiddenSince != null) {
            Duration away = Duration.between(hiddenSince, at);
            if (away.compareTo(LONG_ABSENCE) >= 0) {
                found.add(new Signal(Signal.Type.AWAY, hiddenSince, null, away.toSeconds()));
            }
            hiddenSince = null;
        }
    }

    private void snapshot(Event event) {
        String now = event.text();
        if (now == null) {   // too large to record
            files.remove(event.path());
            return;
        }
        String before = files.get(event.path());
        // After "git stash pop" or an undo in the terminal, the long text is an old acquaintance
        if (before != null && now.length() - before.length() > LARGE_TEXT && !known(now.strip())) {
            found.add(new Signal(Signal.Type.CHANGED_OUTSIDE, event.at(), event.path(),
                    now.length() - before.length()));
        }
        if (before != null && !before.equals(now)) {
            remember(before);
        }
        files.put(event.path(), now);
    }

    private void edit(Event event) {
        String before = files.get(event.path());
        if (before == null || event.ops() == null) {
            return;
        }
        for (Op op : event.ops()) {
            if (op.text().length() > LARGE_TEXT && !known(op.text().strip())) {
                found.add(new Signal(event.pasted() ? Signal.Type.LARGE_PASTE : Signal.Type.SUDDEN_TEXT, event.at(),
                        event.path(), op.text().length()));
            }
        }
        String after = apply(before, event.ops());
        for (Op op : event.ops()) {
            if (op.len() > LARGE_TEXT / 2 && op.from() + op.len() <= before.length()) {
                remember(before.substring(op.from(), op.from() + op.len()));
            }
        }
        files.put(event.path(), after);
    }

    /** All changes refer to the text before the event, so the last one in the text comes first. */
    static String apply(String text, List<Op> ops) {
        StringBuilder result = new StringBuilder(text);
        ops.stream().sorted(Comparator.comparingInt(Op::from).reversed()).forEach(op -> {
            if (op.from() + op.len() <= result.length()) {   // otherwise something is missing in the recording
                result.replace(op.from(), op.from() + op.len(), op.text());
            }
        });
        return result.toString();
    }

    private boolean known(String text) {
        return files.values().stream().anyMatch(f -> f.contains(text))
                || removed.stream().anyMatch(r -> r.contains(text));
    }

    private void remember(String text) {
        removed.addLast(text);
        if (removed.size() > REMEMBERED) {
            removed.removeFirst();
        }
    }

    private static long seconds(Event event) {
        try {
            return event.data() == null ? 0 : Long.parseLong(event.data().getOrDefault("seconds", "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
