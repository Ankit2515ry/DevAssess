package dev.devassess.workspace.infra.persistence;

import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import java.time.Duration;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** State changes are UPDATEs that also check the old state (ADR-020). */
@Repository
public class SandboxStore {

    private static final String ENDING = "('DESTROYING','DESTROYED','FAILED','LOST')";
    private static final String FINISHED = "('DESTROYED','FAILED','LOST')";

    private final JdbcClient jdbc;

    SandboxStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Gives a session a sandbox: a warm one if there is one, otherwise a new one. SKIP LOCKED: if two
     * sessions start at the same moment, they never get the same warm sandbox.
     *
     * @return the id; for a warm sandbox it is not s.id()
     */
    public UUID start(Sandbox s) {
        Optional<UUID> warm = values(jdbc.sql("""
                UPDATE sandboxes SET session_id = :session, user_id = :user, starter_key = :starter,
                       starter_sha256 = :sha256, visible_test_command = :tests, practice = :practice, recorded = :recorded,
                       continued = :continued, last_manifest_key = :manifest, last_autosave_at = :savedAt,
                       lost_at = :lostAt, state = 'HYDRATING', next_attempt_at = now(), provisioning_since = now(),
                       last_activity_at = now(), state_changed_at = now(), version = version + 1
                WHERE id = (SELECT b.id FROM sandboxes b JOIN nodes n ON n.id = b.node_id
                            WHERE b.session_id IS NULL AND b.state = 'WARM' AND n.state = 'ACTIVE'
                              AND b.stack_profile = :stack AND b.image_digest = :image
                              AND b.reserved_mb = :reserved AND b.limit_mb = :limit
                            ORDER BY b.created_at LIMIT 1 FOR UPDATE OF b SKIP LOCKED)
                RETURNING id
                """), s).query(UUID.class).optional();
        if (warm.isPresent()) {
            return warm.get();
        }
        insert(s);
        return s.id();
    }

    /** @param s without a session, it becomes WARM */
    public void insert(Sandbox s) {
        values(jdbc.sql("""
                INSERT INTO sandboxes (id, session_id, user_id, stack_profile, image_digest, starter_key,
                                       starter_sha256, state, reserved_mb, limit_mb, visible_test_command, practice, recorded,
                                       continued, last_manifest_key, last_autosave_at, lost_at, last_activity_at)
                VALUES (:id, :session, :user, :stack, :image, :starter, :sha256, 'CREATING', :reserved, :limit,
                        :tests, :practice, :recorded, :continued, :manifest, :savedAt, :lostAt, now())
                """), s).param("id", s.id()).update();
    }

    private static JdbcClient.StatementSpec values(JdbcClient.StatementSpec sql, Sandbox s) {
        return sql.param("session", s.sessionId(), Types.OTHER).param("user", s.userId(), Types.OTHER)
                .param("stack", s.stackProfile()).param("image", s.imageDigest())
                .param("starter", s.starterKey(), Types.VARCHAR).param("sha256", s.starterSha256(), Types.VARCHAR)
                .param("reserved", s.reservedMb()).param("limit", s.limitMb())
                .param("tests", s.visibleTestCommand(), Types.VARCHAR)
                .param("practice", s.practice()).param("recorded", s.recorded()).param("continued", s.continued())
                .param("manifest", s.lastManifestKey(), Types.VARCHAR)
                .param("savedAt", time(s.lastAutosaveAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("lostAt", time(s.lostAt()), Types.TIMESTAMP_WITH_TIMEZONE);
    }

    private static OffsetDateTime time(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    public Optional<Sandbox> find(UUID id) {
        return jdbc.sql("SELECT * FROM sandboxes WHERE id = :id").param("id", id).query(Sandbox.class).optional();
    }

    /** The sandbox that a session uses now, or the last one if all are finished. */
    public Optional<Sandbox> findBySession(UUID sessionId) {
        return jdbc.sql("SELECT * FROM sandboxes WHERE session_id = :id ORDER BY state IN " + ENDING
                + ", state_changed_at DESC LIMIT 1")
                .param("id", sessionId).query(Sandbox.class).optional();
    }

    /** The same, and nobody else can change it until the transaction ends. */
    public Optional<Sandbox> lockLive(UUID sessionId) {
        return jdbc.sql("SELECT * FROM sandboxes WHERE session_id = :id AND state NOT IN " + ENDING + " FOR UPDATE")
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
                            WHERE state IN ('CREATING','HYDRATING','SUSPENDING','DESTROYING')
                              AND next_attempt_at <= now()
                            ORDER BY next_attempt_at LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING *
                """).param("seconds", time.toSeconds()).query(Sandbox.class).optional();
    }

    /** Only if it is still in the same state. */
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

    /** @param next HYDRATING, or WARM if it has no session yet */
    public boolean created(UUID id, String containerId, SandboxState next) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = :next, container_id = :container, version = version + 1,
                       state_changed_at = now()
                WHERE id = :id AND state = 'CREATING'
                """).param("id", id).param("container", containerId).param("next", next.name()).update() == 1;
    }

    public boolean ready(UUID id) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'READY', version = version + 1, state_changed_at = now(),
                       last_activity_at = now(), lost_at = NULL,
                       moved_at = CASE WHEN lost_at IS NOT NULL THEN now() ELSE moved_at END,
                       moved_saved_at = CASE WHEN lost_at IS NOT NULL THEN last_autosave_at ELSE moved_saved_at END
                WHERE id = :id AND state = 'HYDRATING'
                """).param("id", id).update() == 1;
    }

    /** DESTROYING wins over everything else: the session is over. */
    public int destroySandboxOf(UUID sessionId) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'DESTROYING', next_attempt_at = now(), version = version + 1,
                       state_changed_at = now()
                WHERE session_id = :id AND state NOT IN ('DESTROYING','DESTROYED','FAILED','LOST')
                """).param("id", sessionId).update();
    }

    /** The session goes on in another sandbox, or without one. */
    public boolean end(UUID id, SandboxState from, SandboxState to) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = :to, next_attempt_at = now(), version = version + 1,
                       state_changed_at = now()
                WHERE id = :id AND state = :from
                """).param("id", id).param("from", from.name()).param("to", to.name()).update() == 1;
    }

    /** Practice sandboxes that nobody has used for some time (design 03 §13). */
    public int suspendIdle(Duration limit) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'SUSPENDING', next_attempt_at = now(), provisioning_since = now(),
                       version = version + 1, state_changed_at = now()
                WHERE state = 'READY' AND practice
                  AND coalesce(last_activity_at, state_changed_at) < now() - :seconds * interval '1 second'
                  AND node_id IN (SELECT id FROM nodes WHERE state = 'ACTIVE')
                """).param("seconds", limit.toSeconds()).update();
    }

    public void saved(UUID id, String manifestKey, Instant at) {
        jdbc.sql("UPDATE sandboxes SET last_manifest_key = :key, last_autosave_at = :at WHERE id = :id")
                .param("id", id).param("key", manifestKey, Types.VARCHAR)
                .param("at", time(at), Types.TIMESTAMP_WITH_TIMEZONE).update();
    }

    /** It has no container any more, only an autosave. @param reason why it could not be continued, or null */
    public boolean suspended(UUID id, String reason) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'SUSPENDED', node_id = NULL, container_id = NULL, lost_at = NULL,
                       failure_reason = :reason, version = version + 1, state_changed_at = now()
                WHERE id = :id AND state IN ('CREATING','HYDRATING','SUSPENDING')
                """).param("id", id).param("reason", reason, Types.VARCHAR).update() == 1;
    }

    /** What a host says about one sandbox. Only the host that really has it counts. */
    public void report(UUID id, String nodeId, long idleSeconds, String manifestKey, Instant savedAt) {
        jdbc.sql("""
                UPDATE sandboxes SET
                       last_activity_at = greatest(last_activity_at, now() - :idle * interval '1 second'),
                       last_manifest_key = CASE WHEN :savedAt > coalesce(last_autosave_at, '-infinity')
                                                THEN :key ELSE last_manifest_key END,
                       last_autosave_at = greatest(last_autosave_at, :savedAt)
                WHERE id = :id AND node_id = :node AND state IN ('READY','SUSPENDING')
                """).param("id", id).param("node", nodeId).param("idle", idleSeconds)
                .param("key", manifestKey, Types.VARCHAR)
                .param("savedAt", time(savedAt), Types.TIMESTAMP_WITH_TIMEZONE).update();
    }

    /** Locks one sandbox whose host is DOWN, so that several instances share the work. */
    public Optional<Sandbox> nextOnLostHost() {
        return jdbc.sql("""
                SELECT b.* FROM sandboxes b JOIN nodes n ON n.id = b.node_id
                WHERE n.state = 'DOWN' AND b.state NOT IN ('DESTROYED','FAILED','LOST')
                ORDER BY b.id LIMIT 1 FOR UPDATE OF b SKIP LOCKED
                """).query(Sandbox.class).optional();
    }

    // ---- warm sandboxes

    public record Pool(String stackProfile, String imageDigest, int reservedMb, int limitMb, int target, int ready,
            int starting) {
    }

    /** Remembers what sandboxes of this stack look like now. The target stays as it is. */
    public void rememberStack(Sandbox s) {
        jdbc.sql("""
                INSERT INTO warm_pools (stack_profile, image_digest, reserved_mb, limit_mb)
                VALUES (:stack, :image, :reserved, :limit)
                ON CONFLICT (stack_profile) DO UPDATE SET image_digest = excluded.image_digest,
                    reserved_mb = excluded.reserved_mb, limit_mb = excluded.limit_mb
                """).param("stack", s.stackProfile()).param("image", s.imageDigest())
                .param("reserved", s.reservedMb()).param("limit", s.limitMb()).update();
    }

    public List<Pool> pools() {
        return jdbc.sql("""
                SELECT p.*, count(b.id) FILTER (WHERE b.state = 'WARM') AS ready,
                       count(b.id) FILTER (WHERE b.state = 'CREATING') AS starting
                FROM warm_pools p LEFT JOIN sandboxes b ON b.stack_profile = p.stack_profile
                     AND b.session_id IS NULL AND b.state IN ('WARM','CREATING')
                GROUP BY p.stack_profile ORDER BY p.stack_profile
                """).query(Pool.class).list();
    }

    public boolean setTarget(String stackProfile, int target) {
        return jdbc.sql("UPDATE warm_pools SET target = :target WHERE stack_profile = :stack")
                .param("stack", stackProfile).param("target", target).update() == 1;
    }

    /** Removes warm sandboxes that are too many, too old, or of an older image. */
    public int destroyUselessWarm(Duration maxAge) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'DESTROYING', next_attempt_at = now(), version = version + 1,
                       state_changed_at = now()
                WHERE session_id IS NULL AND state = 'WARM' AND id IN (
                    SELECT b.id FROM (SELECT id, stack_profile, image_digest, reserved_mb, limit_mb, created_at,
                                             row_number() OVER (PARTITION BY stack_profile ORDER BY created_at DESC) AS n
                                      FROM sandboxes WHERE session_id IS NULL AND state = 'WARM') b
                    JOIN warm_pools p ON p.stack_profile = b.stack_profile
                    WHERE b.n > p.target OR b.image_digest <> p.image_digest OR b.reserved_mb <> p.reserved_mb
                       OR b.limit_mb <> p.limit_mb OR b.created_at < now() - :age * interval '1 second')
                """).param("age", maxAge.toSeconds()).update();
    }

    /** A person waits for memory, so a warm sandbox has to go. Only one at a time. */
    public boolean sacrificeWarm() {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'DESTROYING', next_attempt_at = now(), version = version + 1,
                       state_changed_at = now()
                WHERE id = (SELECT id FROM sandboxes WHERE session_id IS NULL AND state = 'WARM'
                            ORDER BY created_at LIMIT 1 FOR UPDATE SKIP LOCKED)
                  AND NOT EXISTS (SELECT 1 FROM sandboxes WHERE session_id IS NULL AND state = 'DESTROYING')
                """).update() == 1;
    }

    /** Does anybody wait for a place on a host? Then no new warm sandboxes are made. */
    public boolean somebodyWaits() {
        return jdbc.sql("""
                SELECT exists(SELECT 1 FROM sandboxes WHERE state = 'CREATING' AND session_id IS NOT NULL
                              AND node_id IS NULL)
                """).query(Boolean.class).single();
    }

    // ---- for the operations page

    public List<Sandbox> list(SandboxState state, int max) {
        return jdbc.sql("SELECT * FROM sandboxes WHERE " + (state == null ? "state NOT IN " + FINISHED
                : "state = :state") + " ORDER BY id DESC LIMIT :max")
                .param("state", state == null ? "" : state.name()).param("max", max).query(Sandbox.class).list();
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

    /** Of these ids, the ones that should have a container on this host. */
    public List<UUID> living(Collection<UUID> ids, String nodeId) {
        return ids.isEmpty() ? List.of() : jdbc.sql(
                "SELECT id FROM sandboxes WHERE id IN (:ids) AND node_id = :node AND state NOT IN " + FINISHED)
                .param("ids", ids).param("node", nodeId).query(UUID.class).list();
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

    /** A warm sandbox whose container died has nothing worth repairing. */
    public int removeDeadWarm(String nodeId, Collection<UUID> running) {
        return jdbc.sql("""
                UPDATE sandboxes SET state = 'DESTROYING', next_attempt_at = now(), version = version + 1,
                       state_changed_at = now()
                WHERE node_id = :node AND session_id IS NULL AND state = 'WARM'
                  AND state_changed_at < now() - interval '15 seconds' AND NOT (id = ANY(:running))
                """).param("node", nodeId).param("running", running.toArray(UUID[]::new)).update();
    }
}
