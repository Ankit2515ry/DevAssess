package dev.devassess.grading.model;

import java.math.BigDecimal;

/**
 * A test that must appear in the report (design 04 §9.2). The validation writes this list once, so
 * grading notices when a test is missing.
 *
 * @param id class and method, for example TodoRulesTest#rejectsALongTitle
 * @param category null for canaries, which give no points
 */
public record ExpectedTest(String id, Visibility visibility, String category, BigDecimal weight, String displayName) {

    public enum Visibility {
        VISIBLE, HIDDEN, CANARY
    }
}
