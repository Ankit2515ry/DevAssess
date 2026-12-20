package dev.devassess.workspace.infra.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class NodeStore {

    private final JdbcClient jdbc;

    NodeStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A host that was DOWN is ACTIVE again. DRAINING stays: a person decided that. */
    public void heartbeat(String id, String zone, String agentUrl, int capacityMb, int usedMb) {
        jdbc.sql("""
                INSERT INTO nodes (id, az, agent_url, state, capacity_mb, used_mb, last_heartbeat_at)
                VALUES (:id, :zone, :url, 'ACTIVE', :capacity, :used, now())
                ON CONFLICT (id) DO UPDATE SET az = excluded.az, agent_url = excluded.agent_url,
                    capacity_mb = greatest(excluded.capacity_mb, nodes.reserved_mb),
                    used_mb = excluded.used_mb, last_heartbeat_at = now(),
                    state = CASE WHEN nodes.state = 'DOWN' THEN 'ACTIVE' ELSE nodes.state END
                """)
                .param("id", id).param("zone", zone).param("url", agentUrl).param("capacity", capacityMb)
                .param("used", usedMb).update();
    }

    public int markSilentNodesDown() {
        return jdbc.sql("""
                UPDATE nodes SET state = 'DOWN'
                WHERE state <> 'DOWN' AND last_heartbeat_at < now() - interval '30 seconds'
                """).update();
    }

    /**
     * The best hosts first (design 03 §4): fill a host up to 85% before using the next one, so that
     * empty hosts can be switched off.
     */
    public List<String> candidates(int neededMb) {
        return jdbc.sql("""
                SELECT id FROM nodes
                WHERE state = 'ACTIVE' AND last_heartbeat_at > now() - interval '30 seconds'
                  AND reserved_mb + :mb <= capacity_mb
                ORDER BY (reserved_mb + :mb) * 100.0 / capacity_mb <= 85 DESC,
                         reserved_mb * 1.0 / capacity_mb DESC, id
                LIMIT 10
                """).param("mb", neededMb).query(String.class).list();
    }

    /**
     * The check and the change are one statement, so two sandboxes can never take the same memory.
     *
     * @return false if somebody else was faster
     */
    public boolean reserve(String id, int mb) {
        return jdbc.sql("""
                UPDATE nodes SET reserved_mb = reserved_mb + :mb
                WHERE id = :id AND state = 'ACTIVE' AND reserved_mb + :mb <= capacity_mb
                """).param("id", id).param("mb", mb).update() == 1;
    }

    public void release(String id, int mb) {
        jdbc.sql("UPDATE nodes SET reserved_mb = greatest(reserved_mb - :mb, 0) WHERE id = :id")
                .param("id", id).param("mb", mb).update();
    }

    /** @param state ACTIVE, DRAINING or DOWN */
    public record Node(String id, String az, String state, int capacityMb, int reservedMb, Integer usedMb,
            Instant lastHeartbeatAt) {
    }

    public List<Node> list() {
        return jdbc.sql("SELECT * FROM nodes ORDER BY id").query(Node.class).list();
    }

    public Optional<Node> find(String id) {
        return jdbc.sql("SELECT * FROM nodes WHERE id = :id").param("id", id).query(Node.class).optional();
    }

    public Optional<String> agentUrl(String id) {
        return jdbc.sql("SELECT agent_url FROM nodes WHERE id = :id").param("id", id)
                .query(String.class).optional();
    }
}
