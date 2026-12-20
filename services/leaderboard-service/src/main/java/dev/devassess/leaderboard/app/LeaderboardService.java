package dev.devassess.leaderboard.app;

import dev.devassess.leaderboard.domain.Contest;
import dev.devassess.leaderboard.domain.Standing;
import dev.devassess.leaderboard.infra.persistence.ContestStore;
import dev.devassess.leaderboard.infra.persistence.StandingStore;
import dev.devassess.leaderboard.infra.persistence.StandingStore.Cell;
import dev.devassess.leaderboard.infra.redis.RankingCache;
import dev.devassess.leaderboard.infra.redis.RankingCache.Slice;
import dev.devassess.platform.web.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Reads rankings: from Valkey if possible, otherwise from PostgreSQL. */
@Service
public class LeaderboardService {

    public static final int PAGE_SIZE = 50;
    private static final int NEIGHBOURS = 2;

    public enum State {
        LIVE, FROZEN, FINAL
    }

    public record Row(int rank, UUID userId, String displayName, BigDecimal points, int penaltySeconds,
            List<Result> problems) {
    }

    public record Result(String label, BigDecimal points, int attempts) {
    }

    /** @param total of people in the ranking */
    public record Page(State state, int total, int page, int pageSize, List<ContestStore.Problem> problems,
            List<Row> rows) {
    }

    /** @param rank null as long as none of my submissions counts */
    public record MyRank(State state, Integer rank, int total, List<Row> rows) {
    }

    private final ContestStore contests;
    private final StandingStore standings;
    private final RankingCache cache;
    private final JsonMapper json;

    LeaderboardService(ContestStore contests, StandingStore standings, RankingCache cache, JsonMapper json) {
        this.contests = contests;
        this.standings = standings;
        this.cache = cache;
        this.json = json;
    }

    /** @return JSON: all users get the same text, so it is calculated once and kept for 5 seconds */
    public String page(String slug, int page) {
        Contest contest = contest(slug);
        return cache.page(contest.id(), page, () -> {
            Slice slice = slice(contest, page * PAGE_SIZE, PAGE_SIZE);
            return json.writeValueAsString(new Page(state(contest), slice.total(), page, PAGE_SIZE,
                    contests.problems(contest.id()), rows(contest, slice.rows())));
        });
    }

    public MyRank mine(String slug, UUID user) {
        Contest contest = contest(slug);
        Optional<Integer> cached = contest.finalized() ? Optional.empty()
                : cache.position(RankingCache.publicKey(contest.id()), user);
        int position = cached.orElseGet(() -> all(contest).stream().map(Standing::userId).toList().indexOf(user));
        if (position < 0) {
            return new MyRank(state(contest), null, slice(contest, 0, 1).total(), List.of());
        }
        int from = Math.max(0, position - NEIGHBOURS);
        Slice slice = slice(contest, from, position - from + NEIGHBOURS + 1);
        Integer rank = slice.rows().stream().filter(s -> s.userId().equals(user)).map(Standing::rank)
                .findFirst().orElse(null);
        return new MyRank(state(contest), rank, slice.total(), rows(contest, slice.rows()));
    }

    private Slice slice(Contest contest, int from, int size) {
        Optional<Slice> cached = contest.finalized() ? Optional.empty()
                : cache.slice(RankingCache.publicKey(contest.id()), from, size);
        return cached.orElseGet(() -> {
            List<Standing> all = all(contest);
            return new Slice(all.stream().skip(from).limit(size).toList(), all.size());
        });
    }

    private List<Standing> all(Contest contest) {
        return contest.finalized() ? standings.finalRanking(contest.id())
                : standings.ranking(contest, contest.publicUntil());
    }

    private List<Row> rows(Contest contest, List<Standing> ranking) {
        List<UUID> users = ranking.stream().map(Standing::userId).toList();
        Map<UUID, String> names = contests.names(users);
        Map<UUID, List<Result>> results = standings.cells(contest, contest.publicUntil(), users).stream()
                .collect(Collectors.groupingBy(Cell::userId, Collectors.mapping(
                        c -> new Result(c.label(), c.points(), c.attempts()), Collectors.toList())));
        return ranking.stream().map(s -> new Row(s.rank(), s.userId(),
                names.getOrDefault(s.userId(), "Player " + s.userId().toString().substring(32)), s.points(),
                s.penaltySeconds(), results.getOrDefault(s.userId(), List.of()))).toList();
    }

    private static State state(Contest contest) {
        return contest.finalized() ? State.FINAL : contest.frozen(Instant.now()) ? State.FROZEN : State.LIVE;
    }

    private Contest contest(String slug) {
        return contests.find(slug).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CONTEST_NOT_FOUND",
                "Contest not found", "The leaderboard does not know this contest."));
    }
}
