package dev.devassess.platform.events;

import java.util.Map;
import java.util.UUID;

/**
 * A command, not an event: please tell this person.
 *
 * @param type decides the text, for example CONTEST_RESULT
 * @param data what the text needs, such as the title of the contest
 */
public record SendNotificationV1(UUID userId, String type, Map<String, String> data) {
}
