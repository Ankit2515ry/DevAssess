package dev.devassess.identity.infra.persistence;

import dev.devassess.platform.events.AuditRecordedV1;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class AuditStore {

    public record Entry(UUID id, Instant at, String service, UUID actorId, String actorName, String action,
            String target, String reason, Map<String, String> details) {
    }

    private final JdbcClient jdbc;
    private final JsonMapper json;

    AuditStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void add(UUID id, Instant at, String service, AuditRecordedV1 entry) {
        jdbc.sql("""
                INSERT INTO audit_log (id, at, service, actor_id, action, target, reason, details)
                VALUES (:id, :at, :service, :actor, :action, :target, :reason, :details::jsonb) ON CONFLICT DO NOTHING
                """).param("id", id).param("at", at.atOffset(ZoneOffset.UTC)).param("service", service)
                .param("actor", entry.actorId()).param("action", entry.action()).param("target", entry.target())
                .param("reason", entry.reason(), java.sql.Types.VARCHAR)
                .param("details", json.writeValueAsString(entry.details() == null ? Map.of() : entry.details()))
                .update();
    }

    /** Newest first. @param before the last entry of the page before, or null */
    public List<Entry> page(UUID before, int size) {
        return jdbc.sql("""
                SELECT a.*, u.display_name FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id
                WHERE cast(:before AS uuid) IS NULL
                   OR (a.at, a.id) < (SELECT b.at, b.id FROM audit_log b WHERE b.id = :before)
                ORDER BY a.at DESC, a.id DESC LIMIT :size
                """).param("before", before, java.sql.Types.OTHER).param("size", size)
                .query((row, n) -> new Entry(row.getObject("id", UUID.class), row.getTimestamp("at").toInstant(),
                        row.getString("service"), row.getObject("actor_id", UUID.class),
                        row.getString("display_name"), row.getString("action"), row.getString("target"),
                        row.getString("reason"), json.readValue(row.getString("details"), new TypeReference<>() { })))
                .list();
    }

    /** Recent audit entries belonging to one user, for self-service data export (FR-3). */
    public List<Entry> ofActor(UUID actorId, int limit) {
        return jdbc.sql("""
                SELECT a.*, u.display_name FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id
                WHERE a.actor_id = :actor
                ORDER BY a.at DESC, a.id DESC LIMIT :size
                """).param("actor", actorId).param("size", limit)
                .query((row, n) -> new Entry(row.getObject("id", UUID.class), row.getTimestamp("at").toInstant(),
                        row.getString("service"), row.getObject("actor_id", UUID.class),
                        row.getString("display_name"), row.getString("action"), row.getString("target"),
                        row.getString("reason"), json.readValue(row.getString("details"), new TypeReference<>() { })))
                .list();
    }
}
