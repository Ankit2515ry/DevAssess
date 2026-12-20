package dev.devassess.challenge.api;

import dev.devassess.challenge.app.PublishingService;
import dev.devassess.challenge.app.PublishingService.Registered;
import dev.devassess.challenge.domain.GradingSpec;
import dev.devassess.challenge.domain.NewVersion;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For challenge-cli and submission-service. The gateway never routes /internal. */
@RestController
@Hidden
class PublishingController {

    private static final String PUBLISH = "hasAuthority('SCOPE_challenge.publish')";

    record StackProfile(@NotBlank String imageDigest, @Min(128) @Max(65_536) int reservationMb,
            @Min(128) @Max(65_536) int limitMb, @NotBlank String visibleTestCommand) {
    }

    private final PublishingService publishing;

    PublishingController(PublishingService publishing) {
        this.publishing = publishing;
    }

    @PutMapping("/internal/v1/stack-profiles/{id}")
    @PreAuthorize(PUBLISH)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveStackProfile(@PathVariable @Pattern(regexp = "[a-z0-9-]{1,60}@[0-9]{1,4}") String id,
            @Valid @RequestBody StackProfile profile) {
        publishing.saveStackProfile(id, profile.imageDigest(), profile.reservationMb(), profile.limitMb(),
                profile.visibleTestCommand());
    }

    @PostMapping("/internal/v1/challenges/{slug}/versions")
    @PreAuthorize(PUBLISH)
    Registered register(@PathVariable String slug, @Valid @RequestBody NewVersion version) {
        return publishing.register(slug, version);
    }

    @PostMapping("/internal/v1/challenge-versions/{id}:publish")
    @PreAuthorize(PUBLISH)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void publish(@PathVariable UUID id) {
        publishing.publish(id);
    }

    @GetMapping("/internal/v1/challenge-versions/{id}/grading")
    @PreAuthorize("hasAuthority('SCOPE_challenge.read')")
    GradingSpec grading(@PathVariable UUID id, @RequestParam String stack) {
        return publishing.grading(id, stack);
    }
}
