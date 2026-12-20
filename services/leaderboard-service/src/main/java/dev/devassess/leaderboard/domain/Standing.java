package dev.devassess.leaderboard.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/** @param penaltySeconds decides between equal points: less is better */
public record Standing(UUID userId, int rank, BigDecimal points, int penaltySeconds) {

    private static final long PENALTY_LIMIT = 10_000_000;

    /** Points and penalty in one number, because a sorted set has only one (design 05 §4). */
    public double score() {
        long hundredths = points.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        return hundredths * PENALTY_LIMIT + (PENALTY_LIMIT - 1 - Math.min(penaltySeconds, PENALTY_LIMIT - 1));
    }

    public static Standing of(UUID userId, int rank, double score) {
        long value = (long) score;
        return new Standing(userId, rank, BigDecimal.valueOf(value / PENALTY_LIMIT, 2),
                (int) (PENALTY_LIMIT - 1 - value % PENALTY_LIMIT));
    }
}
