package dev.devassess.assessment.api;

import dev.devassess.assessment.app.SessionService;
import dev.devassess.assessment.domain.Session;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For submission-service only. The gateway never routes /internal. */
@RestController
@PreAuthorize("hasAuthority('SCOPE_assessment.permits')")
class InternalPermitController {

    enum Kind {
        MANUAL, FINAL
    }

    /** @param permitId chosen by the caller, so a repeated request gets the same permit */
    record PermitRequest(@NotNull UUID permitId, @NotNull UUID userId, @NotNull Kind kind) {
    }

    record Permit(UUID permitId, UUID challengeVersionId, String stackProfile, UUID contestId) {
    }

    private final SessionService sessions;

    InternalPermitController(SessionService sessions) {
        this.sessions = sessions;
    }

    @PostMapping("/internal/v1/sessions/{id}/submission-permits")
    Permit permit(@PathVariable UUID id, @Valid @RequestBody PermitRequest request) {
        Session session = sessions.permitSubmission(id, request.userId(), request.permitId(),
                request.kind() == Kind.FINAL);
        return new Permit(request.permitId(), session.challengeVersionId(), session.stackProfile(),
                session.contestId());
    }

    @PostMapping("/internal/v1/sessions/{id}/submission-permits/{permitId}:release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void release(@PathVariable UUID id, @PathVariable UUID permitId) {
        sessions.releasePermit(id, permitId);
    }
}
