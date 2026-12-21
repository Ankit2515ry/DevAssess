package dev.devassess.assessment.api;

import dev.devassess.assessment.app.SessionService;
import dev.devassess.assessment.domain.Session;
import dev.devassess.assessment.domain.SessionMode;
import dev.devassess.assessment.domain.SessionStatus;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** For ai-assistant-service only, which checks the owner. The gateway never routes /internal. */
@RestController
class InternalSessionController {

    record SessionInfo(UUID id, UUID userId, SessionMode mode, SessionStatus status, UUID challengeVersionId,
            String aiPolicy, boolean recorded) {
    }

    private final SessionService sessions;

    InternalSessionController(SessionService sessions) {
        this.sessions = sessions;
    }

    @GetMapping("/internal/v1/sessions/{id}")
    @PreAuthorize("hasAuthority('SCOPE_assessment.read')")
    SessionInfo session(@PathVariable UUID id) {
        Session s = sessions.get(id);
        return new SessionInfo(s.id(), s.userId(), s.mode(), s.status(), s.challengeVersionId(), s.aiPolicy(),
                s.recorded());
    }
}
