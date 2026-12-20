package dev.devassess.platform.events;

/** Kafka topics (design 05 §6). The key is the session id, or the submission id for
 * grading. It keeps the events of one session or submission in order. */
public final class Topics {

    public static final String SESSION_EVENTS = "assessment.session-events.v1";
    public static final String SANDBOX_EVENTS = "workspace.sandbox-events.v1";
    public static final String GRADING_JOBS = "grading.jobs.v1";
    public static final String GRADING_RESULTS = "grading.results.v1";
    public static final String SUBMISSION_EVENTS = "submission.events.v1";

    private Topics() {
    }
}
