package dev.devassess.activity.api;

import dev.devassess.activity.domain.RecordedSession;
import dev.devassess.activity.domain.Signal;
import dev.devassess.activity.domain.Signals;
import dev.devassess.activity.infra.messaging.EventPublisher;
import dev.devassess.activity.infra.mongo.ActivityStore;
import dev.devassess.activity.infra.mongo.SessionStore;
import dev.devassess.platform.events.ActivityRecordedV1.Event;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.web.ApiException;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Only administrators, until organizations bring the role REVIEWER. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
class ReviewController {

    private static final int SESSIONS_PER_PAGE = 50;
    private static final int MINUTES_PER_PAGE = 60;

    /** @param userName null if we do not know it yet */
    record SessionView(RecordedSession session, String userName) {
    }

    record Timeline(List<Event> events, String next) {
    }

    private final SessionStore sessions;
    private final ActivityStore activity;
    private final EventPublisher publisher;

    ReviewController(SessionStore sessions, ActivityStore activity, EventPublisher publisher) {
        this.sessions = sessions;
        this.activity = activity;
        this.publisher = publisher;
    }

    /** @param before the id of the last session that the page shows already */
    @GetMapping("/api/v1/review/sessions")
    List<SessionView> list(@RequestParam(required = false) String contest,
            @RequestParam(required = false) UUID before) {
        List<RecordedSession> page = sessions.page(contest, before, SESSIONS_PER_PAGE);
        Map<UUID, String> names = sessions.names(page.stream().map(RecordedSession::userId).toList());
        return page.stream().map(s -> new SessionView(s, names.get(s.userId()))).toList();
    }

    @GetMapping("/api/v1/review/sessions/{id}")
    SessionView session(@PathVariable UUID id) {
        RecordedSession session = find(id);
        return new SessionView(session, sessions.names(Set.of(session.userId())).get(session.userId()));
    }

    /** What happened, in order. First the audit entry, then the answer: without the one, no other. */
    @GetMapping("/api/v1/review/sessions/{id}/timeline")
    Timeline timeline(@PathVariable UUID id,
            @RequestParam(required = false) @Pattern(regexp = "\\d{1,15}\\.\\d{1,5}") String cursor,
            @AuthenticationPrincipal Jwt user) {
        RecordedSession session = find(id);
        publisher.audit(new AuditRecordedV1(UUID.fromString(user.getSubject()), "RECORDING_VIEWED", "session/" + id,
                null, Map.of("owner", session.userId().toString())));
        ActivityStore.Page page = activity.page(id, cursor, MINUTES_PER_PAGE);
        return new Timeline(page.events(), page.next());
    }

    @GetMapping("/api/v1/review/sessions/{id}/integrity")
    List<Signal> signals(@PathVariable UUID id) {
        RecordedSession session = find(id);
        return Signals.in(activity.all(id), session.endedAt() == null ? Instant.now() : session.endedAt());
    }

    private RecordedSession find(UUID id) {
        return sessions.find(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND",
                "Recording not found", "There is no recording of this session."));
    }
}
