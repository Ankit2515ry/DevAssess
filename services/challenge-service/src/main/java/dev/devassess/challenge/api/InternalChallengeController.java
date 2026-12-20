package dev.devassess.challenge.api;

import dev.devassess.challenge.app.CatalogService;
import dev.devassess.challenge.domain.CurrentVersion;
import dev.devassess.challenge.domain.LaunchSpec;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** For other services only. The gateway never routes /internal. */
@RestController
@Hidden
class InternalChallengeController {

    private final CatalogService catalog;

    InternalChallengeController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/internal/v1/challenges/{slug}/stacks/{stackProfile}")
    @PreAuthorize("hasAuthority('SCOPE_challenge.read')")
    LaunchSpec launchSpec(@PathVariable String slug, @PathVariable String stackProfile) {
        return catalog.launchSpec(slug, stackProfile);
    }

    @GetMapping("/internal/v1/challenges/{slug}")
    @PreAuthorize("hasAuthority('SCOPE_challenge.read')")
    CurrentVersion current(@PathVariable String slug) {
        return catalog.currentVersion(slug);
    }

    @GetMapping("/internal/v1/challenge-versions/{id}/stacks/{stackProfile}")
    @PreAuthorize("hasAuthority('SCOPE_challenge.read')")
    LaunchSpec launchSpec(@PathVariable UUID id, @PathVariable String stackProfile) {
        return catalog.launchSpec(id, stackProfile);
    }
}
