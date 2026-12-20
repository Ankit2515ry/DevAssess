-- Suspend and resume, recovery from a lost host, and warm pools (design 03 §5, §7, §12, §13).

-- Warm sandboxes have no session yet, so they have no starter files either.
ALTER TABLE sandboxes ALTER COLUMN starter_key DROP NOT NULL;
ALTER TABLE sandboxes ALTER COLUMN starter_sha256 DROP NOT NULL;
ALTER TABLE sandboxes ADD CHECK (session_id IS NULL OR starter_key IS NOT NULL AND starter_sha256 IS NOT NULL);

ALTER TABLE sandboxes ADD COLUMN practice boolean NOT NULL DEFAULT false;        -- may be suspended
ALTER TABLE sandboxes ADD COLUMN continued boolean NOT NULL DEFAULT false;       -- not the first one of its session
ALTER TABLE sandboxes ADD COLUMN lost_at timestamptz;                            -- its work is being moved from a lost host
ALTER TABLE sandboxes ADD COLUMN moved_at timestamptz;                           -- and this is when that was done
ALTER TABLE sandboxes ADD COLUMN moved_saved_at timestamptz;                     -- with the autosave of this moment

-- LOST is now an end: the work continues in a new sandbox with a new id (ADR-033). After a reset, the
-- old sandbox may still be DESTROYING while the new one is already CREATING.
DROP INDEX sandboxes_one_live_per_session;
CREATE UNIQUE INDEX sandboxes_one_live_per_session ON sandboxes (session_id)
    WHERE session_id IS NOT NULL AND state NOT IN ('DESTROYING','DESTROYED','FAILED','LOST');
DROP INDEX sandboxes_on_node;
CREATE INDEX sandboxes_on_node ON sandboxes (node_id) WHERE state NOT IN ('DESTROYED','FAILED','LOST');
DROP INDEX sandboxes_to_do;
CREATE INDEX sandboxes_to_do ON sandboxes (next_attempt_at)
    WHERE state IN ('CREATING','HYDRATING','SUSPENDING','DESTROYING');
CREATE INDEX sandboxes_warm ON sandboxes (stack_profile, created_at) WHERE session_id IS NULL AND state = 'WARM';

-- Each stack profile that was used once. An administrator sets the target; 0 means no warm sandboxes.
CREATE TABLE warm_pools (
    stack_profile text PRIMARY KEY,
    image_digest  text NOT NULL,
    reserved_mb   int  NOT NULL,
    limit_mb      int  NOT NULL,
    target        int  NOT NULL DEFAULT 0 CHECK (target BETWEEN 0 AND 20)
);
