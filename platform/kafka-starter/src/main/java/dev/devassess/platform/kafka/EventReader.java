package dev.devassess.platform.kafka;

import dev.devassess.platform.events.EventEnvelope;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads events in two steps, because one topic carries several types: first the envelope, then the
 * data of the types that the listener knows. It can skip types that were added later.
 */
public class EventReader {

    private final JsonMapper json;

    EventReader(JsonMapper json) {
        this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    }

    public EventEnvelope<JsonNode> read(String message) {
        return json.readValue(message, new TypeReference<>() { });
    }

    public <T> T data(EventEnvelope<JsonNode> event, Class<T> type) {
        return json.treeToValue(event.data(), type);
    }
}
