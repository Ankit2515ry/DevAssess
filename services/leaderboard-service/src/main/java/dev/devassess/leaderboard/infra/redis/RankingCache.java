package dev.devassess.leaderboard.infra.redis;

import dev.devassess.leaderboard.domain.Contest;
import dev.devassess.leaderboard.domain.Standing;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.DefaultTypedTuple;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.stereotype.Component;

/**
 * Rankings as sorted sets: a skip list keeps them in order, so a new result and "my rank" cost only
 * O(log n), like std::set with an index. It is a copy. PostgreSQL has the truth, so a failure of
 * Valkey makes the leaderboard slower, but never wrong.
 */
@Component
public class RankingCache {

    private static final Logger log = LoggerFactory.getLogger(RankingCache.class);
    private static final Duration KEEP = Duration.ofDays(7);
    private static final Duration PAGE_AGE = Duration.ofSeconds(5);

    /** @param total of people in the ranking */
    public record Slice(List<Standing> rows, int total) {
    }

    private final StringRedisTemplate redis;

    RankingCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** What everybody sees. It stands still during the freeze. */
    public static String publicKey(UUID contest) {
        return "lb:" + contest;
    }

    /** With the newest results. */
    public static String liveKey(UUID contest) {
        return "lb:" + contest + ":live";
    }

    public void put(String key, Contest contest, Standing standing) {
        attempt(() -> {
            redis.opsForZSet().add(key, standing.userId().toString(), standing.score());
            return redis.expireAt(key, contest.endsAt().plus(KEEP));
        });
    }

    /** Builds the set under another name and then swaps it: readers never see half of it. */
    public void replace(String key, Contest contest, List<Standing> ranking) {
        attempt(() -> {
            if (ranking.isEmpty()) {
                return redis.delete(key);
            }
            String next = key + ":next";
            redis.delete(next);
            Set<TypedTuple<String>> all = new HashSet<>();
            ranking.forEach(s -> all.add(new DefaultTypedTuple<>(s.userId().toString(), s.score())));
            redis.opsForZSet().add(next, all);
            redis.expireAt(next, contest.endsAt().plus(KEEP));
            redis.rename(next, key);
            return true;
        });
    }

    /** @return nothing if Valkey does not answer, or if it does not know this ranking */
    public Optional<Slice> slice(String key, int from, int size) {
        return attempt(() -> {
            Long total = redis.opsForZSet().zCard(key);
            if (total == null || total == 0) {
                return null;
            }
            Set<TypedTuple<String>> found = redis.opsForZSet().reverseRangeWithScores(key, from, from + size - 1L);
            List<Standing> rows = new ArrayList<>();
            double last = Double.NaN;
            int rank = 0;
            for (TypedTuple<String> entry : found) {
                if (rows.isEmpty() || entry.getScore() != last) {
                    // Equal results share a rank, so it is the number of better ones + 1
                    Long better = redis.opsForZSet().count(key, entry.getScore() + 1, Double.POSITIVE_INFINITY);
                    rank = better.intValue() + 1;
                    last = entry.getScore();
                }
                rows.add(Standing.of(UUID.fromString(entry.getValue()), rank, entry.getScore()));
            }
            return new Slice(rows, total.intValue());
        });
    }

    /** @return the position from 0, or -1 if this user is not in the ranking; nothing without Valkey */
    public Optional<Integer> position(String key, UUID user) {
        return attempt(() -> {
            if (!Boolean.TRUE.equals(redis.hasKey(key))) {
                return null;
            }
            Long position = redis.opsForZSet().reverseRank(key, user.toString());
            return position == null ? -1 : position.intValue();
        });
    }

    /** One calculation serves all browsers for 5 seconds. */
    public String page(UUID contest, int page, Supplier<String> calculate) {
        String key = "lb:" + contest + ":page:" + page;
        return attempt(() -> redis.opsForValue().get(key)).orElseGet(() -> {
            String value = calculate.get();
            attempt(() -> {
                redis.opsForValue().set(key, value, PAGE_AGE);
                return true;
            });
            return value;
        });
    }

    private static <T> Optional<T> attempt(Supplier<T> work) {
        try {
            return Optional.ofNullable(work.get());
        } catch (RuntimeException e) {
            log.warn("Valkey does not answer, PostgreSQL is used instead: {}", e.toString());
            return Optional.empty();
        }
    }
}
