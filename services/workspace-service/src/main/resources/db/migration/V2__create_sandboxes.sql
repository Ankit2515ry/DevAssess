-- Hosts and sandboxes (design 05 §2.4). snapshot_requests comes with submissions in Phase 2.

CREATE TABLE nodes (
    id                text PRIMARY KEY,
    az                text NOT NULL,
    agent_url         text NOT NULL,
    state             text NOT NULL CHECK (state IN ('ACTIVE','FULL','DRAINING','DOWN')),
    capacity_mb       int  NOT NULL,
    reserved_mb       int  NOT NULL DEFAULT 0,
    used_mb           int,                                  -- from heartbeats
    images            text[] NOT NULL DEFAULT '{}',
    last_heartbeat_at timestamptz,
    CHECK (reserved_mb BETWEEN 0 AND capacity_mb)
);

CREATE TABLE sandboxes (
    id                uuid PRIMARY KEY,
    session_id        uuid,                                 -- null while WARM
    user_id           uuid,
    stack_profile     text NOT NULL,
    image_digest      text NOT NULL,
    starter_key       text NOT NULL,
    starter_sha256    char(64) NOT NULL,
    node_id           text REFERENCES nodes(id),            -- set when memory is reserved there
    container_id      text,
    state             text NOT NULL CHECK (state IN ('WARM','CREATING','HYDRATING','READY','SUSPENDING',
                                     'SUSPENDED','LOST','DESTROYING','DESTROYED','FAILED')),
    reserved_mb       int  NOT NULL,
    limit_mb          int  NOT NULL,
    next_attempt_at   timestamptz NOT NULL DEFAULT now(),   -- when a worker may work on it
    provisioning_since timestamptz NOT NULL DEFAULT now(),
    state_changed_at  timestamptz NOT NULL DEFAULT now(),
    last_activity_at  timestamptz,
    last_manifest_key text,
    last_autosave_at  timestamptz,
    failure_reason    text,
    version           int  NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX sandboxes_one_live_per_session ON sandboxes (session_id)
    WHERE session_id IS NOT NULL AND state NOT IN ('DESTROYED','FAILED');
CREATE INDEX sandboxes_on_node ON sandboxes (node_id) WHERE state NOT IN ('DESTROYED','FAILED');
CREATE INDEX sandboxes_to_do ON sandboxes (next_attempt_at) WHERE state IN ('CREATING','HYDRATING','DESTROYING');
