package dev.devassess.identity.api;

import dev.devassess.identity.domain.User;
import dev.devassess.identity.infra.persistence.UserStore;
import dev.devassess.platform.web.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MeController {

    record Me(UUID id, String displayName, String email, String avatarUrl, List<String> roles) {
    }

    private final UserStore users;

    MeController(UserStore users) {
        this.users = users;
    }

    @GetMapping("/api/v1/me")
    Me me(@AuthenticationPrincipal Jwt token) {
        User user = users.find(UUID.fromString(token.getSubject())).filter(User::active)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Unauthorized",
                        "This account is not active."));
        return new Me(user.id(), user.displayName(), user.email(), user.avatarUrl(), user.roles());
    }
}
