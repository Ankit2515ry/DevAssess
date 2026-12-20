package dev.devassess.activity.api;

import dev.devassess.activity.app.RecordingService;
import dev.devassess.platform.events.ActivityRecordedV1.Event;
import dev.devassess.platform.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@RestController
class ActivityController {

    /** Kafka takes messages up to 1 MB. */
    private static final int MAX_BYTES = 900_000;

    /** @param id the same batch sent again has the same id, and is stored once */
    record Batch(UUID id, List<Event> events) {
    }

    private final RecordingService recording;
    private final JsonMapper json;

    ActivityController(RecordingService recording, JsonMapper json) {
        this.recording = recording;
        this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
    }

    /** Reads the body by hand, because its size must be limited before it is in the memory. */
    @PostMapping("/api/v1/sessions/{sessionId}/activity:batch")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void batch(@PathVariable UUID sessionId, HttpServletRequest request, @AuthenticationPrincipal Jwt user)
            throws IOException {
        byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (body.length > MAX_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "BATCH_TOO_LARGE", "Batch too large",
                    "Send at most " + MAX_BYTES + " bytes.");
        }
        Batch batch;
        try {
            batch = json.readValue(body, Batch.class);
        } catch (JacksonException e) {
            throw invalid();
        }
        if (batch == null || batch.id() == null || batch.events() == null || batch.events().isEmpty()
                || batch.events().size() > RecordingService.MAX_EVENTS || batch.events().contains(null)) {
            throw invalid();
        }
        recording.record(sessionId, UUID.fromString(user.getSubject()), batch.id(), batch.events());
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ACTIVITY", "Invalid activity",
                "Send 1 to " + RecordingService.MAX_EVENTS + " entries with an id.");
    }
}
