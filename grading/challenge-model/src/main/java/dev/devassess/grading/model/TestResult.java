package dev.devassess.grading.model;

/** @param message only for people who may see it: it can show what a hidden test checks */
public record TestResult(String id, Status status, long durationMs, String message) {

    public enum Status {
        PASSED, FAILED, ERROR, SKIPPED,
        /** The time was over before this test finished. */
        TIMEOUT,
        /** Expected, but not in the report. */
        MISSING
    }
}
