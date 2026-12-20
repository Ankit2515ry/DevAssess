package dev.devassess.submission.app;

import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.GradingJobRequestedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import dev.devassess.submission.domain.CodeChange;
import dev.devassess.submission.domain.Fingerprint;
import dev.devassess.submission.domain.Submission;
import dev.devassess.submission.infra.persistence.AttemptStore;
import dev.devassess.submission.infra.persistence.FingerprintStore;
import dev.devassess.submission.infra.persistence.SubmissionStore;
import dev.devassess.submission.infra.storage.CodeArchives;
import java.io.IOException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import tools.jackson.databind.json.JsonMapper;

/**
 * What reviewers see. Every look at the work of another person is written down, in the same
 * transaction: if it cannot be written down, there is nothing to see (design 06 §13).
 */
@Service
public class ReviewService {

    /** Below this, honest solutions of a small task can be equally similar. */
    private static final int SIMILAR_PERCENT = 70;
    private static final Logger log = LoggerFactory.getLogger(ReviewService.class);

    public record Similar(UUID submissionId, UUID sessionId, UUID userId, int percent) {
    }

    private final SubmissionStore submissions;
    private final AttemptStore attempts;
    private final FingerprintStore fingerprints;
    private final CodeArchives archives;
    private final Outbox outbox;
    private final TransactionOperations transaction;
    private final JsonMapper json;

    ReviewService(SubmissionStore submissions, AttemptStore attempts, FingerprintStore fingerprints,
            CodeArchives archives, Outbox outbox, TransactionOperations transaction, JsonMapper json) {
        this.submissions = submissions;
        this.attempts = attempts;
        this.fingerprints = fingerprints;
        this.archives = archives;
        this.outbox = outbox;
        this.transaction = transaction;
        this.json = json;
    }

    @Transactional
    public Submission open(UUID id, UUID reviewer) {
        return look(id, reviewer, "SUBMISSION_VIEWED");
    }

    private Submission look(UUID id, UUID reviewer, String action) {
        Submission submission = find(id);
        outbox.add(Topics.AUDIT_EVENTS, reviewer, "user", reviewer, new AuditRecordedV1(reviewer, action,
                "submission/" + id, null,
                Map.of("owner", submission.userId().toString(), "session", submission.sessionId().toString())));
        return submission;
    }

    @Transactional
    public List<CodeChange> changes(UUID id, UUID reviewer) {
        Submission submission = look(id, reviewer, "CODE_VIEWED");
        if (submission.resultAttempt() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_RESULT", "No result yet", "It is not graded yet.");
        }
        try {
            return archives.changes(json.readValue(attempts.rules(id, submission.resultAttempt()).job(),
                    GradingJobRequestedV1.class));
        } catch (NoSuchKeyException e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILES_NOT_FOUND", "Files not found",
                    "The files of this submission are not stored any more.");
        } catch (SdkException | IOException e) {
            log.warn("The files of submission {} cannot be read: {}", id, e.toString());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", "Storage unavailable",
                    "The files cannot be read right now.");
        }
    }

    /** One entry per person, the most similar one first. A sign for a person to look, never a verdict. */
    public List<Similar> similar(UUID id) {
        Set<Long> mine = fingerprints.find(id);
        if (mine.size() < Fingerprint.MIN_HASHES) {
            return List.of();
        }
        Map<UUID, Similar> best = new HashMap<>();
        for (FingerprintStore.Other other : fingerprints.others(id)) {
            int percent = Fingerprint.similarity(mine, other.hashes());
            if (percent >= SIMILAR_PERCENT) {
                best.merge(other.userId(), new Similar(other.submissionId(), other.sessionId(), other.userId(), percent),
                        (a, b) -> a.percent() >= b.percent() ? a : b);
            }
        }
        return best.values().stream().sorted(Comparator.comparingInt(Similar::percent).reversed()).limit(20).toList();
    }

    /** Prepares the comparison in the background, because reading an archive takes time. */
    @Scheduled(fixedDelay = 5_000)
    void fingerprint() {
        try {
            while (Boolean.TRUE.equals(transaction.execute(tx -> fingerprints.next().map(this::fingerprint)
                    .orElse(false)))) {
                log.debug("One more submission can be compared");
            }
        } catch (SdkException e) {
            log.warn("Submissions cannot be compared right now: {}", e.toString());
        }
    }

    private boolean fingerprint(UUID id) {
        Set<Long> hashes = Set.of();
        try {
            hashes = Fingerprint.of(archives.changes(json.readValue(attempts.rules(id, 1).job(),
                    GradingJobRequestedV1.class)));
        } catch (IOException | NoSuchKeyException e) {
            log.warn("Submission {} cannot be compared with others: {}", id, e.toString());
        }
        fingerprints.save(id, hashes);
        return true;
    }

    private Submission find(UUID id) {
        return submissions.find(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SUBMISSION_NOT_FOUND",
                "Submission not found", "There is no submission with this id."));
    }
}
