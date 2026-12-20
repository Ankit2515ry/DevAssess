package dev.devassess.submission.app;

import dev.devassess.platform.web.ApiException;
import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.infra.persistence.SubmissionStore;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Pushes forward whatever is stuck (design 02 §11). It knows nothing about why: a crash, a lost
 * message and a submission that the timer made all look the same, a row that is due.
 */
@Component
class Reconciler {

    private static final Logger log = LoggerFactory.getLogger(Reconciler.class);

    private final SubmissionStore submissions;
    private final SubmissionService service;
    private final GradingService grading;
    private final TransactionOperations transaction;

    Reconciler(SubmissionStore submissions, SubmissionService service, GradingService grading,
            TransactionOperations transaction) {
        this.submissions = submissions;
        this.service = service;
        this.grading = grading;
        this.transaction = transaction;
    }

    @Scheduled(fixedDelay = 2_000)
    void run() {
        Optional<Submission> due;
        while ((due = submissions.claimDue(Duration.ofSeconds(90))).isPresent()) {
            Submission s = due.get();
            try {
                pushForward(s);
            } catch (ApiException e) {
                log.info("Submission {}: {}", s.id(), e.getMessage());   // it knows what to do next
            } catch (RuntimeException e) {
                log.error("Submission {} is stuck in {}", s.id(), s.status(), e);
            }
        }
    }

    private void pushForward(Submission s) {
        switch (s.status()) {
            case SNAPSHOTTING -> service.continueSnapshot(s);
            case QUEUED -> transaction.executeWithoutResult(tx -> {
                submissions.lookAgainIn(s.id(), SubmissionService.RESEND_AFTER);
                grading.sendJobAgain(s.id(), s.currentAttempt());
            });
            case RUNNING -> transaction.executeWithoutResult(tx -> grading.attemptFailed(s, "The grader is silent"));
            default -> { }
        }
    }
}
