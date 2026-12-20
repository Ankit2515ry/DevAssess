-- Submissions and their results (design 05 §2.5).

CREATE TABLE submissions (
    id                   uuid PRIMARY KEY,                  -- UUIDv7, made before the snapshot
    session_id           uuid NOT NULL,
    user_id              uuid NOT NULL,
    contest_id           uuid,
    challenge_version_id uuid NOT NULL,
    stack_profile        text NOT NULL,
    kind                 text NOT NULL CHECK (kind IN ('MANUAL','FINAL')),
    source               text NOT NULL CHECK (source IN ('USER','AUTO_EXPIRY','ADMIN')),
    status               text NOT NULL CHECK (status IN
                         ('SNAPSHOTTING','QUEUED','RUNNING','GRADED','REJECTED','FAILED')),
    phase                text,                              -- while RUNNING: build or tests
    failure_reason       text,                              -- for REJECTED and FAILED
    idempotency_key      uuid,                              -- also the id of the permit
    archive_key          text,
    archive_sha256       char(64),
    archive_bytes        bigint,
    current_attempt      int NOT NULL DEFAULT 1,
    next_attempt_at      timestamptz,                       -- when the reconciler has to look at it
    grader_revision      int,
    score                numeric(6,2),
    max_score            numeric(6,2),
    category_scores      jsonb,                             -- {"validation": {"score": 40.0, "max": 80}}
    ignored_files        text[] NOT NULL DEFAULT '{}',      -- changes that were not graded
    integrity_flags      text[] NOT NULL DEFAULT '{}',
    submitted_at         timestamptz NOT NULL DEFAULT now(),
    graded_at            timestamptz,
    version              int NOT NULL DEFAULT 0
);
-- A rejected submission was never accepted, so it does not use up the only chance
CREATE UNIQUE INDEX one_final_per_session ON submissions (session_id)
    WHERE kind = 'FINAL' AND status <> 'REJECTED';
CREATE UNIQUE INDEX submissions_idem ON submissions (user_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX submissions_session ON submissions (session_id, id DESC);
CREATE INDEX submissions_due ON submissions (next_attempt_at)
    WHERE status IN ('SNAPSHOTTING','QUEUED','RUNNING');

CREATE TABLE grading_attempts (
    submission_id   uuid NOT NULL REFERENCES submissions(id),
    attempt         int  NOT NULL,
    grader_revision int  NOT NULL,
    job             jsonb NOT NULL,                         -- the event GradingJobRequested, to send it again
    expected_tests  jsonb NOT NULL,                         -- the rules of this revision, for the score
    categories      jsonb NOT NULL,
    outcome         text CHECK (outcome IN ('COMPLETED','BUILD_FAILED','BUILD_TIMEOUT','HIDDEN_COMPILE_FAILED',
                                'APP_START_TIMEOUT','JOB_TIMEOUT','INFRA_FAILED')),
    build_log       text,                                   -- of the candidate's own code; they may see it
    grader_host     text,
    image_digest    text,
    worker_version  text,
    log_key         text,                                   -- reviewers only
    started_at      timestamptz,
    finished_at     timestamptz,
    PRIMARY KEY (submission_id, attempt)
);

CREATE TABLE submission_test_results (
    submission_id uuid NOT NULL,
    attempt       int  NOT NULL,
    test_id       text NOT NULL,
    display_name  text,
    visibility    text NOT NULL CHECK (visibility IN ('VISIBLE','HIDDEN','CANARY')),
    category      text,                                     -- null for canaries
    weight        numeric(6,2) NOT NULL,
    status        text NOT NULL CHECK (status IN ('PASSED','FAILED','ERROR','SKIPPED','TIMEOUT','MISSING')),
    duration_ms   bigint,
    message       text,                                     -- returned to candidates only for VISIBLE
    PRIMARY KEY (submission_id, attempt, test_id),
    FOREIGN KEY (submission_id, attempt) REFERENCES grading_attempts (submission_id, attempt)
);
