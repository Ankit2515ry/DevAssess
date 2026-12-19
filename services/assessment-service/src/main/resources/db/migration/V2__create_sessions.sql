-- Sessions (design 05 §2.3). Contests come in Phase 5, and with them the reference of contest_id.

CREATE TABLE sessions (
    id                   uuid PRIMARY KEY,
    user_id              uuid NOT NULL,
    mode                 text NOT NULL CHECK (mode IN ('PRACTICE','TIMED','CONTEST','ASSESSMENT')),
    contest_id           uuid,
    challenge_slug       text NOT NULL,                     -- only for showing lists
    challenge_version_id uuid NOT NULL,
    stack_profile        text NOT NULL,
    status               text NOT NULL CHECK (status IN
                         ('PROVISIONING','ACTIVE','SUBMITTING','EXPIRING','COMPLETED','FAILED','ABANDONED')),
    failure_reason       text,
    time_limit_seconds   int,                               -- null = practice without a limit
    started_at           timestamptz,                       -- when the sandbox was ready
    deadline_at          timestamptz,
    time_credit_seconds  int NOT NULL DEFAULT 0,
    ended_at             timestamptz,
    ai_policy            text NOT NULL,                     -- copied from the challenge version
    rules_accepted_at    timestamptz,
    version              int  NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now()
);
-- At most one open session per user and challenge. Without NULLS NOT DISTINCT, two practice
-- sessions (contest_id = NULL) would count as different.
CREATE UNIQUE INDEX sessions_one_open
    ON sessions (user_id, challenge_version_id, contest_id) NULLS NOT DISTINCT
    WHERE status IN ('PROVISIONING','ACTIVE','SUBMITTING','EXPIRING');
CREATE INDEX sessions_due ON sessions (deadline_at) WHERE status = 'ACTIVE';
CREATE INDEX sessions_waiting ON sessions (created_at) WHERE status = 'PROVISIONING';
CREATE INDEX sessions_user ON sessions (user_id, id DESC);
