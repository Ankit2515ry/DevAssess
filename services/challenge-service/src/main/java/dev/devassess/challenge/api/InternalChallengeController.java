package dev.devassess.challenge.api;

import dev.devassess.challenge.app.CatalogService;
import dev.devassess.challenge.domain.CurrentVersion;
import dev.devassess.challenge.domain.LaunchSpec;
import dev.devassess.challenge.infra.storage.TicketStore;
import io.swagger.v3.oas.annotations.Hidden;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** For other services only. The gateway never routes /internal. */
@RestController
@Hidden
class InternalChallengeController {

    record Ticket(String text) {
    }

    private final CatalogService catalog;
    private final TicketStore tickets;

    InternalChallengeController(CatalogService catalog, TicketStore tickets) {
        this.catalog = catalog;
        this.tickets = tickets;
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

    /** The text of the task, for the tutor. */
    @GetMapping("/internal/v1/challenge-versions/{id}/ticket")
    @PreAuthorize("hasAuthority('SCOPE_challenge.read')")
    Ticket ticket(@PathVariable UUID id) {
        return new Ticket(new String(tickets.read(catalog.ticketKey(id)), StandardCharsets.UTF_8));
    }
}
