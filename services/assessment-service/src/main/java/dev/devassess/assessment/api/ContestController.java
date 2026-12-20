package dev.devassess.assessment.api;

import dev.devassess.assessment.app.ContestService;
import dev.devassess.assessment.app.ContestService.Details;
import dev.devassess.assessment.app.ContestService.NewContest;
import dev.devassess.assessment.app.ContestService.NewProblem;
import dev.devassess.assessment.domain.Contest;
import dev.devassess.assessment.domain.ContestStatus;
import dev.devassess.assessment.infra.persistence.ContestStore.ContestView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ContestController {

    private static final String SLUG = "[a-z0-9-]{1,100}";

    /** @param freezeAt may be null: then the ranking is always public */
    record CreateContest(@NotBlank @Pattern(regexp = SLUG) String slug, @NotBlank @Size(max = 120) String title,
            @NotNull Instant startsAt, @NotNull Instant endsAt, Instant freezeAt,
            @Min(1) @Max(10_000) Integer maxParticipants,
            @NotNull @Size(min = 1, max = 10) List<@Valid @NotNull CreateProblem> problems) {
    }

    record CreateProblem(@NotBlank @Pattern(regexp = SLUG) String challengeSlug, @Min(1) @Max(1000) int points) {
    }

    /** @param serverTime for a right countdown, even if the clock of the browser is wrong */
    record ContestSummary(UUID id, String slug, String title, Instant startsAt, Instant endsAt, Instant freezeAt,
            ContestStatus status, Integer maxParticipants, int participants, boolean registered,
            Instant serverTime) {

        static ContestSummary of(ContestView view) {
            Contest c = view.contest();
            return new ContestSummary(c.id(), c.slug(), c.title(), c.startsAt(), c.endsAt(), c.freezeAt(),
                    c.status(), c.maxParticipants(), view.participants(), view.registered(), Instant.now());
        }
    }

    /** @param openSessionId the session that the user can continue, or null */
    record Problem(String label, String challengeSlug, String title, List<String> stacks, int points,
            UUID openSessionId) {
    }

    /** @param problems null before the start */
    record ContestDetails(ContestSummary contest, List<Problem> problems) {

        static ContestDetails of(Details details) {
            return new ContestDetails(ContestSummary.of(details.view()), details.problems() == null ? null
                    : details.problems().stream().map(p -> new Problem(p.label(), p.challengeSlug(), p.title(),
                            p.stacks(), p.points(), details.openSessions().get(p.challengeVersionId()))).toList());
        }
    }

    private final ContestService contests;

    ContestController(ContestService contests) {
        this.contests = contests;
    }

    @GetMapping("/api/v1/contests")
    List<ContestSummary> list(@AuthenticationPrincipal Jwt user) {
        return contests.list(id(user)).stream().map(ContestSummary::of).toList();
    }

    @GetMapping("/api/v1/contests/{slug}")
    ContestDetails get(@PathVariable String slug, @AuthenticationPrincipal Jwt user) {
        return ContestDetails.of(contests.get(slug, id(user), isAdmin(user)));
    }

    @PostMapping("/api/v1/contests/{slug}/registrations")
    ContestDetails register(@PathVariable String slug, @AuthenticationPrincipal Jwt user) {
        contests.register(slug, id(user));
        return ContestDetails.of(contests.get(slug, id(user), isAdmin(user)));
    }

    @PostMapping("/api/v1/admin/contests")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    ContestDetails create(@Valid @RequestBody CreateContest request, @AuthenticationPrincipal Jwt user) {
        return ContestDetails.of(contests.create(new NewContest(request.slug(), request.title().strip(),
                request.startsAt(), request.endsAt(), request.freezeAt(), request.maxParticipants(),
                request.problems().stream().map(p -> new NewProblem(p.challengeSlug(), p.points())).toList()),
                id(user)));
    }

    @PostMapping("/api/v1/admin/contests/{slug}:cancel")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable String slug, @AuthenticationPrincipal Jwt user) {
        contests.cancel(slug, id(user));
    }

    private static boolean isAdmin(Jwt user) {
        List<String> roles = user.getClaimAsStringList("roles");
        return roles != null && roles.contains("ADMIN");
    }

    private static UUID id(Jwt user) {
        return UUID.fromString(user.getSubject());
    }
}
