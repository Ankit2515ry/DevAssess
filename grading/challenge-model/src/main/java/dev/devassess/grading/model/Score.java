package dev.devassess.grading.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** @param categories points per category, in the order of the manifest */
public record Score(BigDecimal total, BigDecimal max, Map<String, BigDecimal> categories) {

    /**
     * Points of a category × weight of its passed tests / weight of all its tests (design 04 §9.3).
     * Tests that are not expected give no points.
     */
    public static Score of(Map<String, BigDecimal> points, Collection<ExpectedTest> expected,
            Collection<TestResult> results) {
        Set<String> passed = new HashSet<>();
        results.stream().filter(r -> r.status() == TestResult.Status.PASSED).forEach(r -> passed.add(r.id()));
        Map<String, BigDecimal> categories = new LinkedHashMap<>();
        points.forEach((category, max) -> {
            BigDecimal all = BigDecimal.ZERO;
            BigDecimal won = BigDecimal.ZERO;
            for (ExpectedTest test : expected) {
                if (category.equals(test.category())) {
                    all = all.add(test.weight());
                    won = passed.contains(test.id()) ? won.add(test.weight()) : won;
                }
            }
            categories.put(category, all.signum() == 0 ? BigDecimal.ZERO.setScale(2)
                    : max.multiply(won).divide(all, 2, RoundingMode.HALF_UP));
        });
        return new Score(categories.values().stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add),
                points.values().stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add), categories);
    }
}
