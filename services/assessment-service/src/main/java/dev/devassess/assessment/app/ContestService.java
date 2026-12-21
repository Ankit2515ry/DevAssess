package dev.devassess.assessment.app;

import dev.devassess.assessment.domain.Contest;
import dev.devassess.assessment.domain.ContestStatus;
import dev.devassess.assessment.infra.clients.ChallengeClient.CurrentVersion;
import dev.devassess.assessment.infra.persistence.ContestStore;
import dev.devassess.assessment.infra.persistence.ContestStore.ContestView;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.ContestCancelledV1;
import dev.devassess.platform.events.ContestClosedV1;
import dev.devassess.platform.events.ContestEndedV1;
import dev.devassess.platform.events.ContestFrozenV1;
import dev.devassess.platform.events.ContestScheduledV1;
import dev.devassess.platform.events.ContestStartedV1;
import dev.devassess.platform.events.RegistrationCreatedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Contests: who takes part, and when they start, freeze and end (design 02 §8.9, ADR-034). */
@Service
public class ContestService {

    private static final Logger log = LoggerFactory.getLogger(ContestService.class);

    public record NewContest(String slug, String title, Instant startsAt, Instant endsAt, Instant freezeAt,
            Integer maxParticipants, List<NewProblem> problems) {
    }

    public record NewProblem(String challengeSlug, int points) {
    }

    /** @param problems null before the start: nobody may read the tasks early */
    public record Details(ContestView view, List<Contest.Problem> problems, Map<UUID, UUID> openSessions) {
    }

    private final ContestStore contests;
    private final ChallengeGateway challenges;
    private final Outbox outbox;
    private final TransactionOperations transaction;

    ContestService(ContestStore contests, ChallengeGateway challenges, Outbox outbox,
            TransactionOperations transaction) {
        this.contests = contests;
        this.challenges = challenges;
        this.outbox = outbox;
        this.transaction = transaction;
    }

    public List<ContestView> list(UUID userId) {
        return contests.list(userId, 100);
    }

    public Details get(String slug, UUID userId, boolean admin) {
        ContestView view = contests.find(slug, userId).orElseThrow(ContestService::notFound);
        boolean visible = admin || view.contest().started(Instant.now());
        return new Details(view, visible ? contests.problems(view.contest().id()) : null,
                visible ? contests.openSessions(view.contest().id(), userId) : Map.of());
    }

    public Details create(NewContest request, UUID admin) {
        Instant now = Instant.now();
        if (!request.startsAt().isAfter(now) || !request.endsAt().isAfter(request.startsAt())) {
            throw invalid("The contest must start in the future and end after its start.");
        }
        if (request.freezeAt() != null && !(request.freezeAt().isAfter(request.startsAt())
                && request.freezeAt().isBefore(request.endsAt()))) {
            throw invalid("The freeze must be between the start and the end.");
        }
        if (request.problems().stream().map(NewProblem::challengeSlug).distinct().count()
                < request.problems().size()) {
            throw invalid("Each challenge can be in the contest only once.");
        }
        List<Contest.Problem> problems = new ArrayList<>();
        for (NewProblem p : request.problems()) {
            CurrentVersion version = challenges.currentVersion(p.challengeSlug());
            problems.add(new Contest.Problem(version.challengeVersionId(), version.slug(), version.title(),
                    version.stacks(), String.valueOf((char) ('A' + problems.size())), p.points()));
        }
        Contest contest = new Contest(UuidV7.create(), request.slug(), request.title(), request.startsAt(),
                request.endsAt(), request.freezeAt(), ContestStatus.SCHEDULED, request.maxParticipants(), 0);
        try {
            transaction.executeWithoutResult(tx -> {
                contests.insert(contest, problems, admin);
                outbox.add(Topics.AUDIT_EVENTS, admin, "contest", contest.id(),
                        new AuditRecordedV1(admin, "CONTEST_CREATED", "contest/" + contest.slug(), null,
                                Map.of("title", contest.title())));
                publish(contest.id(), new ContestScheduledV1(contest.id(), contest.slug(), contest.title(),
                        contest.startsAt(), contest.freezeAt(), contest.endsAt(), problems.stream()
                                .map(p -> new ContestScheduledV1.Problem(p.challengeVersionId(), p.label(), p.points()))
                                .toList()));
            });
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "CONTEST_EXISTS", "Contest exists",
                    "There is already a contest with the slug \"" + request.slug() + "\".");
        }
        return get(contest.slug(), admin, true);
    }

    public void cancel(String slug, UUID admin) {
        Contest contest = contests.find(slug, admin).orElseThrow(ContestService::notFound).contest();
        boolean cancelled = Boolean.TRUE.equals(transaction.execute(tx -> {
            boolean changed = contests.cancel(contest.id());
            if (changed) {
                outbox.add(Topics.AUDIT_EVENTS, admin, "contest", contest.id(),
                        new AuditRecordedV1(admin, "CONTEST_CANCELLED", "contest/" + contest.slug(), null, Map.of()));
                publish(contest.id(), new ContestCancelledV1(contest.id()));
            }
            return changed;
        }));
        if (!cancelled) {
            throw new ApiException(HttpStatus.CONFLICT, "CONTEST_STARTED", "Contest cannot be cancelled",
                    "Only a contest that has not started can be cancelled.");
        }
    }

    /** Only before the start. Asking twice changes nothing. */
    public void register(String slug, UUID userId) {
        UUID id = contests.find(slug, userId).orElseThrow(ContestService::notFound).contest().id();
        transaction.executeWithoutResult(tx -> {
            // Without the lock, two people could both see one free place
            contests.lock(id);
            ContestView view = contests.find(id, userId).orElseThrow();
            if (view.registered()) {
                return;
            }
            Contest contest = view.contest();
            if (contest.status() != ContestStatus.SCHEDULED || contest.started(Instant.now())) {
                throw new ApiException(HttpStatus.CONFLICT, "REGISTRATION_CLOSED", "Registration is closed",
                        "Registration is only possible before the start of the contest.");
            }
            if (contest.maxParticipants() != null && view.participants() >= contest.maxParticipants()) {
                throw new ApiException(HttpStatus.CONFLICT, "CONTEST_FULL", "Contest is full",
                        "All " + contest.maxParticipants() + " places are taken.");
            }
            contests.register(id, userId).ifPresent(at ->
                    publish(id, new RegistrationCreatedV1(id, userId, at)));
        });
    }

    /** Checks that this user may work on this problem now. */
    ContestEntry entry(UUID contestId, UUID userId, String challengeSlug) {
        ContestView view = contests.find(contestId, userId).orElseThrow(ContestService::notFound);
        if (!view.registered()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_REGISTERED", "Not registered",
                    "You are not registered for this contest.");
        }
        if (!view.contest().running(Instant.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "CONTEST_NOT_RUNNING", "Contest is not running",
                    "The contest has not started yet, or it is over.");
        }
        Contest.Problem problem = contests.problems(contestId).stream()
                .filter(p -> p.challengeSlug().equals(challengeSlug)).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND",
                        "Challenge not found", "This challenge is not part of the contest."));
        return new ContestEntry(contestId, view.contest().slug(), problem.challengeVersionId());
    }

    record ContestEntry(UUID contestId, String slug, UUID challengeVersionId) {
    }

    /**
     * Moves every contest to the status that its times ask for. It can run in many instances: each
     * UPDATE checks the old status, so each change and its event happen once.
     */
    @Scheduled(fixedDelay = 2_000)
    public void followTheClock() {
        transaction.executeWithoutResult(tx -> {
            contests.startDue().forEach(id -> changed(id, new ContestStartedV1(id)));
            contests.freezeDue().forEach(id -> changed(id, new ContestFrozenV1(id)));
            contests.endDue().forEach(id -> changed(id, new ContestEndedV1(id)));
            contests.closeDue().forEach(c -> changed(c.id(), new ContestClosedV1(c.id(), c.acceptedSubmissions())));
        });
    }

    /** Call this inside a transaction. */
    public void submissionAccepted(UUID contestId) {
        contests.countSubmission(contestId);
    }

    /** The final ranking is stored. */
    public void finalized(UUID contestId) {
        if (contests.finalized(contestId)) {
            log.info("Contest {} has its final ranking", contestId);
        }
    }

    private void changed(UUID contestId, Record event) {
        log.info("Contest {}: {}", contestId, event.getClass().getSimpleName());
        publish(contestId, event);
    }

    private void publish(UUID contestId, Record event) {
        outbox.add(Topics.CONTEST_EVENTS, contestId, "contest", contestId, event);
    }

    private static ApiException invalid(String detail) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_CONTEST", "Invalid contest", detail);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "CONTEST_NOT_FOUND", "Contest not found",
                "There is no such contest.");
    }
}
