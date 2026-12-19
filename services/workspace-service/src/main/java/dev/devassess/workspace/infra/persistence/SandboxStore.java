package dev.devassess.workspace.infra.persistence;

import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** State changes are UPDATEs that also check the old state (ADR-020). */
@Repository
public class SandboxStore {

    private static final String FINISHED = "('DESTROYED','FAILED')";

    private final JdbcClient jdbc;

    SandboxStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Sandbox s) {
        jdbc.sql("""
                INSERT INTO sandboxes (id, session_id, user_id, stack_profile, image_digest, starter_key,
                                       starter_sha256, state, reserved_mb, limit_mb, visible_test_command)
                VALUES (:id, :session, :user, :stack, :image, :starter, :sha256, 'CREATING', :reserved, :limit,
                        :tests)
                """)
                .param("id", s.id()).param("session", s.sessionId()).param("user", s.userId())
                .param("stack", s.stackProfile()).param("image", s.imageDigest())
                .param("starter", s.starterKey()).param("sha256", s.starterSha256())
                .param("reserved", s.reservedMb()).param("limit", s.limitMb())
                .param("tests", s.visibleTestCommand())
                .update();
    }

    /** The newest sandbox of a session, also if it is finished. */
    public Optional<Sandbox> findBySession(UUID sessionId) {
        return jdbc.sql("SELECT * FROM sandboxes WHERE session_id = :id ORDER BY id DESC LIMIT 1")
                .param("id", sessionId).query(Sandbox.class).optional();
    }

    /**
     * Takes the next sandbox that needs work. SKIP LOCKED lets several workers do this together
     * without waiting for each other. If the worker crashes, the sandbox becomes free again when
     * the time is over.
     */
    public Optional<Sandbox> claimWork(Duration time) {
        return jdbc.sql("""
                UPDATE sandboxes SET next_attempt_at = now() + :seconds * interval '1 second'
                WHERE id = (SELECT id FROM sandboxes
                            WHERE state IN ('CREATING','HYDRATING','DESTROYING') AND next_attempt_at <= now()
                            ORDER BY next_attempt_at LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING *
                """).param("seconds", time.toSeconds()).query(Sandbox.class).optional();
    }

    public void tryAgainIn(UUID id, SandboxState state, Duration pause) {
        jdbc.sql("""
                UPDATE sandboxes SET next_attempt_at = now() + :seconds * interval '1 second'
                WHERE id = :id AND state = :state
                """).param("id", id).param("state", state.name()).param("seconds", pause.toSeconds()).update();
    }

    public boolean setNode(UUID id, String nodeId) {
        return jdbc.sql("UPDATE sandboxes SET node_id = :node WHERE id = :id AND state = 'CREATING' AND node_id IS NULL")
                .param("id", id).param("node", nodeId).update() == 1;
    }

    public boolean created(UUID id, String containerId) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'HYDRATING', container_id = :container, version = version + 1,
                       state_changed_at = now()
                WHERE id = :id AND state = 'CREATING'
                """).param("id", id).param("container", containerId).update() == 1;
    }

    public boolean ready(UUID id) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'READY', version = version + 1, state_changed_at = now()
                WHERE id = :id AND state = 'HYDRATING'
                """).param("id", id).update() == 1;
    }

    /** DESTROYING wins over everything else: the session is over. */
    public int destroySandboxOf(UUID sessionId) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'DESTROYING', next_attempt_at = now(), version = version + 1,
                       state_changed_at = now()
                WHERE session_id = :id AND state NOT IN ('DESTROYING','DESTROYED','FAILED')
                """).param("id", sessionId).update();
    }

    public boolean destroyed(UUID id) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'DESTROYED', version = version + 1, state_changed_at = now()
                WHERE id = :id AND state = 'DESTROYING'
                """).param("id", id).update() == 1;
    }

    public boolean failed(UUID id, String reason) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'FAILED', failure_reason = :reason, version = version + 1,
                       state_changed_at = now()
                WHERE id = :id AND state IN ('CREATING','HYDRATING')
                """).param("id", id).param("reason", reason).update() == 1;
    }

    /** Of these ids, the ones that should have a container. */
    public List<UUID> living(Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : jdbc.sql(
                "SELECT id FROM sandboxes WHERE id IN (:ids) AND state NOT IN " + FINISHED)
                .param("ids", ids).query(UUID.class).list();
    }

    /**
     * The container of a READY sandbox is not running, for example after a restart of the computer.
     * The files are still there, so create the container again.
     */
    public int repairMissing(String nodeId, Collection<UUID> running) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'CREATING', next_attempt_at = now(), provisioning_since = now(),
                       version = version + 1, state_changed_at = now()
                WHERE node_id = :node AND state = 'READY' AND state_changed_at < now() - interval '15 seconds'
                  AND NOT (id = ANY(:running))
                """).param("node", nodeId).param("running", running.toArray(UUID[]::new)).update();
    }
}
