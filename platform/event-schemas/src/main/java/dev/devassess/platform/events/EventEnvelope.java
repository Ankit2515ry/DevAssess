package dev.devassess.platform.events;

import java.time.Instant;
import java.util.UUID;

/**
 * The outer shape of every event (design 05 §7).
 *
 * @param type what happened, for example SessionCreated
 * @param version of the data for this type
 * @param data a record such as {@link SessionCreatedV1}
 */
public record EventEnvelope<T>(UUID eventId, String type, int version, Instant occurredAt, String producer,
        String aggregateType, UUID aggregateId, T data) {
}
