package dev.devassess.leaderboard.app;

import dev.devassess.leaderboard.domain.Contest;
import dev.devassess.leaderboard.domain.Standing;
import dev.devassess.leaderboard.infra.persistence.ContestStore;
import dev.devassess.leaderboard.infra.persistence.StandingStore;
import dev.devassess.leaderboard.infra.redis.RankingCache;
import dev.devassess.platform.events.ContestFinalizedV1;
import dev.devassess.platform.events.SendNotificationV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.outbox.Outbox;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Keeps the sorted sets up to date and makes the final ranking (design 02 §8.9, ADR-034). */
@Service
public class RankingService {

    private static final Logger log = LoggerFactory.getLogger(RankingService.class);

    private final ContestStore contests;
    private final StandingStore standings;
    private final RankingCache cache;
    private final Outbox outbox;
    private final TransactionOperations transaction;

    RankingService(ContestStore contests, StandingStore standings, RankingCache cache, Outbox outbox,
            TransactionOperations transaction) {
        this.contests = contests;
        this.standings = standings;
        this.cache = cache;
        this.outbox = outbox;
        this.transaction = transaction;
    }

    /** Call this inside a transaction. */
    public void graded(UUID contestId, UUID userId, UUID submissionId, BigDecimal score, BigDecimal maxScore) {
        // One at a time per contest: otherwise an older total could overwrite a newer one
        standings.lock(contestId);
        standings.graded(submissionId, score, maxScore);
        contests.find(contestId).filter(c -> !c.finalized()).ifPresent(contest -> {
            standings.resultOf(contest, Contest.FAR_FUTURE, userId).ifPresent(standing ->
                    cache.put(RankingCache.liveKey(contest.id()), contest, standing));
            standings.resultOf(contest, contest.publicUntil(), userId).ifPresent(standing ->
                    cache.put(RankingCache.publicKey(contest.id()), contest, standing));
        });
    }

    /** Repairs the sets after a failure or a restart of Valkey. */
    @Scheduled(fixedDelay = 60_000)
    @SchedulerLock(name = "rebuild-rankings")
    public void rebuildAll() {
        contests.unfinished().forEach(contest -> transaction.executeWithoutResult(tx -> {
            standings.lock(contest.id());
            cache.replace(RankingCache.liveKey(contest.id()), contest,
                    standings.ranking(contest, Contest.FAR_FUTURE));
            cache.replace(RankingCache.publicKey(contest.id()), contest,
                    standings.ranking(contest, contest.publicUntil()));
        }));
    }

    @Scheduled(fixedDelay = 3_000)
    public void finalizeContests() {
        for (UUID id : standings.readyToFinalize()) {
            transaction.executeWithoutResult(tx -> finalizeContest(id));
        }
    }

    @Scheduled(fixedDelay = 3_000)
    public void recalculateFinalRankings() {
        for (UUID id : standings.toRecalculate()) {
            transaction.executeWithoutResult(tx -> recalculate(id));
        }
    }

    /** A hidden test was corrected after the contest. People whose place or points changed get a message. */
    private void recalculate(UUID id) {
        standings.lock(id);
        if (!standings.markRecalculated(id)) {
            return;
        }
        Contest contest = contests.find(id).orElseThrow();
        Map<UUID, Standing> before = new HashMap<>();
        standings.finalRanking(id).forEach(s -> before.put(s.userId(), s));
        List<Standing> ranking = standings.ranking(contest, Contest.FAR_FUTURE);
        standings.removeFinal(id);
        standings.saveFinal(id, ranking);
        int changed = 0;
        for (Standing s : ranking) {
            Standing old = before.get(s.userId());
            if (old != null && old.rank() == s.rank() && old.points().compareTo(s.points()) == 0) {
                continue;
            }
            changed++;
            outbox.add(Topics.NOTIFICATION_COMMANDS, s.userId(), "contest", id, new SendNotificationV1(s.userId(),
                    "CONTEST_RESULT_CHANGED", Map.of("contestSlug", contest.slug(), "contestTitle", contest.title(),
                            "rankBefore", old == null ? "" : String.valueOf(old.rank()),
                            "rank", String.valueOf(s.rank()), "participants", String.valueOf(ranking.size()),
                            "points", s.points().stripTrailingZeros().toPlainString())));
        }
        log.info("Contest {}: the final ranking was calculated again, {} people have another result", contest.slug(),
                changed);
    }

    private void finalizeContest(UUID id) {
        standings.lock(id);
        if (!standings.markFinal(id)) {
            return;
        }
        Contest contest = contests.find(id).orElseThrow();
        List<Standing> ranking = standings.ranking(contest, Contest.FAR_FUTURE);
        standings.saveFinal(id, ranking);
        compareWithCache(contest, ranking);

        outbox.add(Topics.LEADERBOARD_EVENTS, id, "contest", id, new ContestFinalizedV1(id, ranking.size()));
        for (Standing s : ranking) {
            outbox.add(Topics.NOTIFICATION_COMMANDS, s.userId(), "contest", id, new SendNotificationV1(s.userId(),
                    "CONTEST_RESULT", Map.of("contestSlug", contest.slug(), "contestTitle", contest.title(),
                            "rank", String.valueOf(s.rank()), "participants", String.valueOf(ranking.size()),
                            "points", s.points().stripTrailingZeros().toPlainString())));
        }
        log.info("Contest {} is final: {} people", contest.slug(), ranking.size());
    }

    /** The fast ranking must say the same as the exact one. If not, we want to know. */
    private void compareWithCache(Contest contest, List<Standing> ranking) {
        cache.slice(RankingCache.liveKey(contest.id()), 0, ranking.size() + 1).ifPresent(slice -> {
            Map<UUID, Integer> exact = new HashMap<>();
            ranking.forEach(s -> exact.put(s.userId(), s.rank()));
            long different = slice.rows().stream().filter(s -> !Integer.valueOf(s.rank()).equals(exact.get(s.userId())))
                    .count() + Math.abs(slice.total() - ranking.size());
            if (different > 0) {
                log.warn("Contest {}: {} entries of the sorted set were wrong. PostgreSQL decides.",
                        contest.slug(), different);
            }
        });
    }
}
