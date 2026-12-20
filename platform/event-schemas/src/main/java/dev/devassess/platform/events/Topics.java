package dev.devassess.platform.events;

/**
 * Kafka topics (design 05 §6). The key is the id of the session, submission (grading), contest or
 * user. It keeps the events of one of them in order.
 */
public final class Topics {

    public static final String SESSION_EVENTS = "assessment.session-events.v1";
    public static final String SANDBOX_EVENTS = "workspace.sandbox-events.v1";
    public static final String GRADING_JOBS = "grading.jobs.v1";
    public static final String GRADING_RESULTS = "grading.results.v1";
    public static final String SUBMISSION_EVENTS = "submission.events.v1";
    public static final String CONTEST_EVENTS = "assessment.contest-events.v1";
    public static final String LEADERBOARD_EVENTS = "leaderboard.events.v1";
    public static final String USER_EVENTS = "identity.user-events.v1";
    public static final String NOTIFICATION_COMMANDS = "notification.commands.v1";
    public static final String ACTIVITY_EVENTS = "activity.events.v1";
    public static final String AUDIT_EVENTS = "platform.audit.v1";

    private Topics() {
    }
}
