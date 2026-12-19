package dev.devassess.platform.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

class EventsTest {

    private final JsonMapper json = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    /** Other services read exactly these names. Changing one breaks them. */
    @Test
    void jsonKeepsItsShape() {
        UUID id = new UUID(0, 1);
        var event = new EventEnvelope<>(id, "SandboxReady", 1, Instant.parse("2026-12-19T10:00:00Z"),
                "workspace-service", "sandbox", id, new SandboxReadyV1(id, id));

        assertThat(json.readTree(json.writeValueAsString(event))).isEqualTo(json.readTree("""
                {"eventId": "00000000-0000-0000-0000-000000000001", "type": "SandboxReady", "version": 1,
                 "occurredAt": "2026-12-19T10:00:00Z", "producer": "workspace-service",
                 "aggregateType": "sandbox", "aggregateId": "00000000-0000-0000-0000-000000000001",
                 "data": {"sessionId": "00000000-0000-0000-0000-000000000001",
                          "sandboxId": "00000000-0000-0000-0000-000000000001"}}
                """));
    }

    @Test
    void newFieldsDoNotBreakOldReaders() {
        EventEnvelope<SessionCompletedV1> event = json.readValue("""
                {"type": "SessionCompleted", "version": 1, "addedLater": true,
                 "data": {"sessionId": "00000000-0000-0000-0000-000000000001", "addedLater": 5}}
                """, new TypeReference<>() { });

        assertThat(event.data().sessionId()).isEqualTo(new UUID(0, 1));
    }

    @Test
    void newIdsAreVersion7AndSortByTime() throws InterruptedException {
        UUID first = UuidV7.create();
        Thread.sleep(2);
        UUID second = UuidV7.create();

        assertThat(first.version()).isEqualTo(7);
        assertThat(first.variant()).isEqualTo(2);
        assertThat(first.toString()).isLessThan(second.toString());
    }
}
