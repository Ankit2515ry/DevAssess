package dev.devassess.platform.events;

/** Kafka topics (design 05 §6). The key is always the session id, which keeps its events in order. */
public final class Topics {

    public static final String SESSION_EVENTS = "assessment.session-events.v1";
    public static final String SANDBOX_EVENTS = "workspace.sandbox-events.v1";

    private Topics() {
    }
}
