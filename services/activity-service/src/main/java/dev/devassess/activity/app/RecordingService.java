package dev.devassess.activity.app;

import dev.devassess.activity.domain.RecordedSession;
import dev.devassess.activity.infra.messaging.EventPublisher;
import dev.devassess.activity.infra.mongo.SessionStore;
import dev.devassess.platform.events.ActivityRecordedV1;
import dev.devassess.platform.events.ActivityRecordedV1.Event;
import dev.devassess.platform.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Takes what the editor reports. Nothing in it can be trusted completely: it comes from a browser. */
@Service
public class RecordingService {

    public static final int MAX_EVENTS = 200;
    /** Terminal and tests are missing on purpose. Only stream-gateway reports those. */
    private static final Set<String> FROM_THE_EDITOR = Set.of("SNAPSHOT", "EDIT", "CLOSE", "HIDDEN", "VISIBLE", "GAP");
    private static final int MAX_PATH = 500;
    /** The last changes arrive shortly after the end. */
    private static final Duration AFTER_THE_END = Duration.ofMinutes(1);

    private final SessionStore sessions;
    private final EventPublisher publisher;

    RecordingService(SessionStore sessions, EventPublisher publisher) {
        this.sessions = sessions;
        this.publisher = publisher;
    }

    public void record(UUID sessionId, UUID userId, UUID batchId, List<Event> events) {
        Instant now = Instant.now();
        // Our copy of the session comes through Kafka and can be late. The page tries again after 409.
        RecordedSession session = sessions.find(sessionId).filter(s -> s.userId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NOT_RECORDED", "Not recorded",
                        "This session is not recorded, or not yet."));
        if (session.endedAt() != null && session.endedAt().plus(AFTER_THE_END).isBefore(now)) {
            throw new ApiException(HttpStatus.GONE, "SESSION_OVER", "Session over", "This session is over.");
        }
        List<Event> checked = new ArrayList<>();
        // Never in the future and never backwards, whatever the clock of the browser says
        Instant last = session.createdAt();
        for (Event event : events) {
            check(event);
            Instant at = event.at().isAfter(now) ? now : event.at().isBefore(last) ? last : event.at();
            last = at;
            checked.add(new Event(at, event.type(), event.path(), event.text(), event.ops(), event.pasted(),
                    event.type().equals("GAP") ? event.data() : Map.of()));
        }
        publisher.activity(batchId, new ActivityRecordedV1(sessionId, "EDITOR", checked));
    }

    private static void check(Event event) {
        boolean file = Set.of("SNAPSHOT", "EDIT", "CLOSE").contains(event.type() == null ? "" : event.type());
        boolean good = event.at() != null && FROM_THE_EDITOR.contains(event.type() == null ? "" : event.type())
                && (!file || event.path() != null && event.path().length() <= MAX_PATH)
                && (!"EDIT".equals(event.type()) || event.ops() != null && event.ops().stream()
                        .allMatch(op -> op != null && op.from() >= 0 && op.len() >= 0 && op.text() != null
                                && (long) op.from() + op.len() <= Integer.MAX_VALUE))
                && (event.data() == null || event.data().size() <= 5 && event.data().entrySet().stream()
                        .allMatch(e -> e.getKey().matches("[a-z]{1,20}") && e.getValue() != null
                                && e.getValue().length() <= 50));
        if (!good) {
            throw invalid();
        }
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ACTIVITY", "Invalid activity",
                "An entry of the recording is not valid.");
    }
}
