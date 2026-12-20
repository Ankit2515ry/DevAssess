package dev.devassess.platform.events;

import java.util.Map;
import java.util.UUID;

/**
 * Somebody used a special right, such as looking at the session of another person (design 06 §13).
 *
 * @param target what it was about, for example submission/0193...
 * @param reason in the words of the person; null where none is asked for
 */
public record AuditRecordedV1(UUID actorId, String action, String target, String reason,
        Map<String, String> details) {
}
