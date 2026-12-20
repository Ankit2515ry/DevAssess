package dev.devassess.submission.api;

import dev.devassess.submission.app.RegradeService;
import dev.devassess.submission.app.RegradeService.VersionState;
import dev.devassess.submission.app.ReviewService;
import dev.devassess.submission.app.ReviewService.Similar;
import dev.devassess.submission.domain.CodeChange;
import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.infra.persistence.AttemptStore;
import dev.devassess.submission.infra.persistence.RegradeStore;
import dev.devassess.submission.infra.persistence.SubmissionStore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Reviews and grading again. Only administrators, until organizations bring the role REVIEWER. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
class ReviewController {

    record Overview(SubmissionController.Summary submission, Integer graderRevision, List<String> integrityFlags,
            List<Similar> similar) {
    }

    /** @param resultAttempt the tests, the outcome and the build log are from this attempt */
    record Details(Overview overview, Integer resultAttempt, String outcome, List<AttemptStore.TestRow> tests,
            String buildLog, List<String> ignoredFiles, List<AttemptStore.Attempt> attempts,
            List<RegradeStore.Item> regrades) {
    }

    record Regrade(@NotBlank @Size(max = 500) String reason) {
    }

    record BulkRegrade(@NotNull UUID challengeVersionId, @NotBlank @Size(max = 500) String reason) {
    }

    private final SubmissionStore submissions;
    private final AttemptStore attempts;
    private final RegradeStore regrades;
    private final ReviewService review;
    private final RegradeService regrading;

    ReviewController(SubmissionStore submissions, AttemptStore attempts, RegradeStore regrades, ReviewService review,
            RegradeService regrading) {
        this.submissions = submissions;
        this.attempts = attempts;
        this.regrades = regrades;
        this.review = review;
        this.regrading = regrading;
    }

    /** The results for a list of sessions, at most 100. */
    @GetMapping("/api/v1/review/results")
    List<SubmissionStore.SessionResult> results(@RequestParam @Size(max = 100) List<UUID> session) {
        return submissions.results(session);
    }

    @GetMapping("/api/v1/review/sessions/{sessionId}/submissions")
    List<Overview> ofSession(@PathVariable UUID sessionId) {
        return submissions.listOfSession(sessionId).stream().map(this::overview).toList();
    }

    @GetMapping("/api/v1/review/submissions/{id}")
    Details submission(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        Submission s = review.open(id, id(user));
        Integer attempt = s.resultAttempt();
        AttemptStore.Result result = attempt == null ? null : attempts.result(id, attempt).orElseThrow();
        return new Details(overview(s), attempt, result == null ? null : result.outcome(),
                attempt == null ? List.of() : attempts.allTests(id, attempt),
                result == null ? null : result.buildLog(), s.ignoredFiles(), attempts.history(id),
                regrades.ofSubmission(id));
    }

    @GetMapping("/api/v1/review/submissions/{id}/changes")
    List<CodeChange> changes(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        return review.changes(id, id(user));
    }

    @PostMapping("/api/v1/admin/submissions/{id}:regrade")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void regrade(@PathVariable UUID id, @Valid @RequestBody Regrade request,
            @RequestHeader("Idempotency-Key") UUID key, @AuthenticationPrincipal Jwt user) {
        regrading.one(key, id, request.reason().strip(), id(user));
    }

    @PostMapping("/api/v1/admin/regrades")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void regradeAll(@Valid @RequestBody BulkRegrade request, @RequestHeader("Idempotency-Key") UUID key,
            @AuthenticationPrincipal Jwt user) {
        regrading.allOutdated(key, request.challengeVersionId(), request.reason().strip(), id(user));
    }

    @GetMapping("/api/v1/admin/regrades")
    List<RegradeStore.Regrade> regrades() {
        return regrades.newest(20);
    }

    @GetMapping("/api/v1/admin/regrades/{id}")
    List<RegradeStore.Item> items(@PathVariable UUID id) {
        return regrades.items(id);
    }

    /** Challenge versions with submissions, and whether a newer revision of their hidden tests exists. */
    @GetMapping("/api/v1/admin/graded-versions")
    List<VersionState> versions() {
        return regrading.versions();
    }

    private Overview overview(Submission s) {
        return new Overview(SubmissionController.Summary.of(s), s.graderRevision(), s.integrityFlags(),
                s.contestId() == null ? List.of() : review.similar(s.id()));
    }

    private static UUID id(Jwt user) {
        return UUID.fromString(user.getSubject());
    }
}
