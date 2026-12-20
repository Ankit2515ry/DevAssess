package dev.devassess.submission.api;

import dev.devassess.submission.infra.persistence.SubmissionStore;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** For the operations page (FR-27). */
@RestController
class AdminController {

    private final SubmissionStore submissions;

    AdminController(SubmissionStore submissions) {
        this.submissions = submissions;
    }

    @GetMapping("/api/v1/admin/grading-queue")
    @PreAuthorize("hasRole('ADMIN')")
    SubmissionStore.Queue queue() {
        return submissions.queue();
    }
}
