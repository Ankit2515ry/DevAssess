package dev.devassess.platform.outbox;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Remembers which events were handled, because Kafka can deliver an event twice. */
public class ProcessedEvents {

    private final JdbcClient jdbc;
    private final String consumer;

    ProcessedEvents(JdbcClient jdbc, String consumer) {
        this.jdbc = jdbc;
        this.consumer = consumer;
    }

    /**
     * Call it in the same transaction as the work. If the work fails, the mark is undone too.
     *
     * @return false if this event was handled before
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstTime(UUID eventId) {
        return jdbc.sql("""
                INSERT INTO processed_events (consumer, event_id) VALUES (:consumer, :id) ON CONFLICT DO NOTHING
                """).param("consumer", consumer).param("id", eventId).update() == 1;
    }
}
