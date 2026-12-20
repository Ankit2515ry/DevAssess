package dev.devassess.notification.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * @param type decides the text, here for the email and in the browser for the page
 * @param data what the text needs, such as the title of a contest
 */
public record Notification(UUID id, UUID userId, String type, Map<String, String> data, Instant createdAt,
        boolean read) {

    public static final String RESULT_READY = "RESULT_READY";
    public static final String RESULT_CHANGED = "RESULT_CHANGED";
    public static final String CONTEST_RESULT_CHANGED = "CONTEST_RESULT_CHANGED";
    public static final String CONTEST_STARTING = "CONTEST_STARTING";
    public static final String CONTEST_CANCELLED = "CONTEST_CANCELLED";
    public static final String CONTEST_RESULT = "CONTEST_RESULT";
}
