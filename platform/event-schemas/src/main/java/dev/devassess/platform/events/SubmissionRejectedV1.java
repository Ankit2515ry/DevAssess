package dev.devassess.platform.events;

import java.util.UUID;

/** The files could not be accepted, for example because there are too many. */
public record SubmissionRejectedV1(UUID submissionId, UUID sessionId, UUID userId, String kind, String reason) {
}
