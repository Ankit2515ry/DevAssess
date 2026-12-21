package dev.devassess.identity.api;

import dev.devassess.identity.domain.User;
import dev.devassess.identity.infra.persistence.AuditStore;
import dev.devassess.identity.infra.persistence.UserStore;
import dev.devassess.identity.infra.persistence.UserStore.AccountExport;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserDeletionRequestedV1;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MeController {

    record Me(UUID id, String displayName, String email, String avatarUrl, List<String> roles) {
    }

    record DataExport(Instant exportedAt, AccountExport account, List<AuditStore.Entry> auditEntries) {
    }

    private final UserStore users;
    private final AuditStore audit;
    private final Outbox outbox;

    MeController(UserStore users, AuditStore audit, Outbox outbox) {
        this.users = users;
        this.audit = audit;
        this.outbox = outbox;
    }

    @GetMapping("/api/v1/me")
    Me me(@AuthenticationPrincipal Jwt token) {
        User user = users.find(UUID.fromString(token.getSubject())).filter(User::active)
                .orElseThrow(MeController::inactive);
        return new Me(user.id(), user.displayName(), user.email(), user.avatarUrl(), user.roles());
    }

    @GetMapping("/api/v1/me/export")
    ResponseEntity<DataExport> export(@AuthenticationPrincipal Jwt token) {
        UUID userId = UUID.fromString(token.getSubject());
        AccountExport account = users.exportAccount(userId).orElseThrow(MeController::inactive);
        List<AuditStore.Entry> entries = audit.ofActor(userId, 500);
        audit.add(UuidV7.create(), Instant.now(), "identity-service",
                new AuditRecordedV1(userId, "DATA_EXPORTED", "user/" + userId, null, Map.of()));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"devassess-data.json\"")
                .body(new DataExport(Instant.now(), account, entries));
    }

    @DeleteMapping("/api/v1/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void delete(@AuthenticationPrincipal Jwt token) {
        UUID userId = UUID.fromString(token.getSubject());
        if (!users.markDeletingAndAnonymize(userId)) {
            throw inactive();
        }
        Instant now = Instant.now();
        audit.add(UuidV7.create(), now, "identity-service",
                new AuditRecordedV1(userId, "ACCOUNT_DELETED", "user/" + userId, null, Map.of()));
        outbox.add(Topics.USER_EVENTS, userId, "user", userId, new UserDeletionRequestedV1(userId, now));
    }

    private static ApiException inactive() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Unauthorized",
                "This account is not active.");
    }
}
