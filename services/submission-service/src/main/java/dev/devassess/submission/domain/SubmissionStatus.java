package dev.devassess.submission.domain;

/** Design 02 §9.3 shows the allowed steps between these. */
public enum SubmissionStatus {
    SNAPSHOTTING, QUEUED, RUNNING, GRADED, REJECTED, FAILED;

    /** Nothing will change any more. */
    public boolean finished() {
        return this == GRADED || this == REJECTED || this == FAILED;
    }
}
