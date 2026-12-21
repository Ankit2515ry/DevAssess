package dev.devassess.assessment.api;

import dev.devassess.assessment.app.SessionService;
import dev.devassess.assessment.domain.Session;
import dev.devassess.assessment.domain.SessionMode;
import dev.devassess.assessment.domain.SessionStatus;
import dev.devassess.platform.web.Cursor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SessionController {

    record StartSession(@NotBlank @Pattern(regexp = "[a-z0-9-]{1,100}") String challengeSlug,
            @NotBlank @Pattern(regexp = "[a-z0-9-]{1,60}@[0-9]{1,4}") String stackProfile, SessionMode mode,
            UUID contestId, Boolean rulesAccepted) {
    }

    /**
     * @param timeCreditSeconds already part of deadlineAt
     * @param clockStopped the workspace is moved to another host, and this time does not count
     * @param recorded the page sends what happens in the editor to activity-service
     * @param serverTime lets the page show the right remaining time, even if its clock is wrong
     */
    record SessionResponse(UUID id, SessionStatus status, String failureReason, SessionMode mode,
            String challengeSlug, String stackProfile, Instant createdAt, Instant startedAt, Instant deadlineAt,
            Instant endedAt, int timeCreditSeconds, boolean clockStopped, String contestSlug, boolean recorded,
            String aiPolicy, Instant serverTime) {

        static SessionResponse of(Session s) {
            return new SessionResponse(s.id(), s.status(), s.failureReason(), s.mode(), s.challengeSlug(),
                    s.stackProfile(), s.createdAt(), s.startedAt(), s.deadlineAt(), s.endedAt(),
                    s.timeCreditSeconds(), s.sandboxLostAt() != null, s.contestSlug(), s.recorded(),
                    s.aiPolicy(), Instant.now());
        }
    }

    record SessionPage(List<SessionResponse> items, String nextCursor) {
    }

    private final SessionService sessions;

    SessionController(SessionService sessions) {
        this.sessions = sessions;
    }

    @PostMapping("/api/v1/sessions")
    ResponseEntity<SessionResponse> start(@Valid @RequestBody StartSession request,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID key,
            @AuthenticationPrincipal Jwt user) {
        SessionMode mode = request.mode() == null ? SessionMode.PRACTICE : request.mode();
        Session session = sessions.start(id(user), request.challengeSlug(), request.stackProfile(), mode,
                request.contestId(), Boolean.TRUE.equals(request.rulesAccepted()), key);
        return ResponseEntity.created(URI.create("/api/v1/sessions/" + session.id()))
                .body(SessionResponse.of(session));
    }

    @GetMapping("/api/v1/sessions/{id}")
    SessionResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        return SessionResponse.of(sessions.get(id, id(user)));
    }

    @PostMapping("/api/v1/sessions/{id}:end")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void end(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        sessions.end(id, id(user));
    }

    @GetMapping("/api/v1/me/sessions")
    SessionPage list(@RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit, @AuthenticationPrincipal Jwt user) {
        UUID before = cursor == null || cursor.isBlank() ? null : Cursor.decode(cursor);
        List<Session> found = sessions.list(id(user), before, limit + 1);
        boolean more = found.size() > limit;
        List<Session> items = more ? found.subList(0, limit) : found;
        return new SessionPage(items.stream().map(SessionResponse::of).toList(),
                more ? Cursor.encode(items.getLast().id()) : null);
    }

    private static UUID id(Jwt user) {
        return UUID.fromString(user.getSubject());
    }
}
