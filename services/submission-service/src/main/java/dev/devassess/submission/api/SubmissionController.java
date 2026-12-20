package dev.devassess.submission.api;

import dev.devassess.grading.model.ExpectedTest.Visibility;
import dev.devassess.submission.app.SubmissionService;
import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.domain.SubmissionKind;
import dev.devassess.submission.domain.SubmissionSource;
import dev.devassess.submission.domain.SubmissionStatus;
import dev.devassess.submission.infra.persistence.AttemptStore;
import dev.devassess.submission.infra.redis.SubmissionStreams;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What a candidate may see is decided here, in one place (design 04 §10). */
@RestController
class SubmissionController {

    record Submit(@NotNull SubmissionKind kind) {
    }

    record Summary(UUID id, UUID sessionId, SubmissionKind kind, SubmissionSource source, SubmissionStatus status,
            String phase, String failureReason, BigDecimal score, BigDecimal maxScore, Instant submittedAt,
            Instant gradedAt) {

        static Summary of(Submission s) {
            return new Summary(s.id(), s.sessionId(), s.kind(), s.source(), s.status(), s.phase(), s.failureReason(),
                    s.score(), s.maxScore(), s.submittedAt(), s.gradedAt());
        }
    }

    record SubmissionList(List<Summary> items) {
    }

    /** @param message only for visible tests: it would show what a hidden test checks */
    record Test(String name, boolean hidden, String category, String status, Long durationMs, String message) {

        static Test of(AttemptStore.TestRow test) {
            boolean hidden = test.visibility() != Visibility.VISIBLE;
            return hidden ? new Test(test.displayName(), true, test.category(), test.status(), null, null)
                    : new Test(test.testId(), false, test.category(), test.status(), test.durationMs(), test.message());
        }
    }

    /**
     * @param categories points per category: {"validation": {"score": 40.0, "max": 80}}
     * @param integrityWarning somebody changed the results of the tests
     */
    record Details(Summary submission, String outcome, JsonNode categories, List<Test> tests, String buildLog,
            List<String> ignoredFiles, boolean integrityWarning) {
    }

    private final SubmissionService submissions;
    private final AttemptStore attempts;
    private final SubmissionStreams streams;
    private final JsonMapper json;

    SubmissionController(SubmissionService submissions, AttemptStore attempts, SubmissionStreams streams,
            JsonMapper json) {
        this.submissions = submissions;
        this.attempts = attempts;
        this.streams = streams;
        this.json = json;
    }

    /** 202 means: your files are stored safely, and they will be graded. */
    @PostMapping("/api/v1/sessions/{sessionId}/submissions")
    ResponseEntity<Summary> submit(@PathVariable UUID sessionId, @Valid @RequestBody Submit request,
            @RequestHeader("Idempotency-Key") UUID key, @AuthenticationPrincipal Jwt user) {
        Submission submission = submissions.submit(id(user), sessionId, request.kind(), key);
        return ResponseEntity.accepted().location(URI.create("/api/v1/submissions/" + submission.id()))
                .body(Summary.of(submission));
    }

    @GetMapping("/api/v1/sessions/{sessionId}/submissions")
    SubmissionList list(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        return new SubmissionList(submissions.list(sessionId, id(user)).stream().map(Summary::of).toList());
    }

    @GetMapping("/api/v1/submissions/{id}")
    Details get(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        Submission s = submissions.get(id, id(user));
        if (s.status() != SubmissionStatus.GRADED) {
            return new Details(Summary.of(s), null, null, List.of(), null, List.of(), false);
        }
        AttemptStore.Result result = attempts.result(id, s.currentAttempt()).orElseThrow();
        return new Details(Summary.of(s), result.outcome(), json.readTree(s.categoryScores()),
                attempts.tests(id, s.currentAttempt()).stream().map(Test::of).toList(), result.buildLog(),
                s.ignoredFiles(), s.integrityFlags().contains("INTEGRITY_REVIEW"));
    }

    @GetMapping(path = "/api/v1/submissions/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> events(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        submissions.get(id, id(user));   // 404 if it belongs to somebody else
        return ResponseEntity.ok().header("X-Accel-Buffering", "no").body(streams.open(id));
    }

    private static UUID id(Jwt user) {
        return UUID.fromString(user.getSubject());
    }
}
