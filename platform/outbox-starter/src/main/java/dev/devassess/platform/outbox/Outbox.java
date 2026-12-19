package dev.devassess.platform.outbox;

import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.UuidV7;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Saves events in the same database transaction as the change they describe (design 02 §10).
 * Either both are stored or neither. {@link OutboxRelay} sends them to Kafka afterwards, so a
 * crash or a stopped Kafka only delays an event and never loses it.
 */
public class Outbox {

    private static final Pattern RECORD_NAME = Pattern.compile("(\\w+)V(\\d+)");

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Tracer tracer;
    private final Propagator propagator;
    private final String producer;

    Outbox(JdbcClient jdbc, JsonMapper json, Tracer tracer, Propagator propagator, String producer) {
        this.jdbc = jdbc;
        this.json = json;
        this.tracer = tracer;
        this.propagator = propagator;
        this.producer = producer;
    }

    /**
     * Must be called inside a transaction; without one it throws an exception.
     *
     * @param key events with the same key stay in order
     * @param data a record named Type + V + version, such as SessionCreatedV1
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String topic, UUID key, String aggregateType, UUID aggregateId, Record data) {
        Matcher name = RECORD_NAME.matcher(data.getClass().getSimpleName());
        if (!name.matches()) {
            throw new IllegalArgumentException("Event records need a name like SessionCreatedV1");
        }
        var event = new EventEnvelope<>(UuidV7.create(), name.group(1), Integer.parseInt(name.group(2)),
                Instant.now(), producer, aggregateType, aggregateId, data);
        // seq, not the id, decides the order: two ids made in the same millisecond are not ordered
        jdbc.sql("""
                INSERT INTO outbox (id, topic, msg_key, event_type, payload, headers)
                VALUES (:id, :topic, :key, :type, cast(:payload AS jsonb), cast(:headers AS jsonb))
                """)
                .param("id", event.eventId()).param("topic", topic).param("key", key.toString())
                .param("type", event.type()).param("payload", json.writeValueAsString(event))
                .param("headers", json.writeValueAsString(traceHeaders()))
                .update();
    }

    /** The current trace, so that it continues in the service that receives the event. */
    private Map<String, String> traceHeaders() {
        Map<String, String> headers = new HashMap<>();
        Span span = tracer == null ? null : tracer.currentSpan();
        if (span != null && propagator != null) {
            propagator.inject(span.context(), headers, Map::put);
        }
        return headers;
    }
}
