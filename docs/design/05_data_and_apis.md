# 05 · Data Model and APIs

← [Back to the index](README.md)

This is the reference sheet: every table, key, bucket, topic and endpoint, with its owner. When code and this file disagree, fix one of them in the same pull request.

---

## 1. Ownership map and database users

| Store | Owner | Contents |
|---|---|---|
| PostgreSQL `identity` | identity-service | users, identities, roles, OAuth2 clients and authorizations |
| PostgreSQL `challenge` | challenge-service | stack profiles, challenges, versions, stacks, grader revisions |
| PostgreSQL `assessment` | assessment-service | sessions, contests, problems, registrations |
| PostgreSQL `workspace` | workspace-service | nodes, sandboxes, snapshot requests |
| PostgreSQL `submission` | submission-service | submissions, attempts, test results |
| PostgreSQL `leaderboard` | leaderboard-service | submissions of contests, final standings |
| PostgreSQL `notification` | notification-service | notifications with the state of their email, preferences, contact read model |
| PostgreSQL `ai` | ai-assistant-service | chats, usage |
| MongoDB `activity` | activity-service | activity buckets |
| Valkey/Redis | several, by key prefix (§4) | sessions, routes, tickets, pools, leaderboards, budgets |
| S3 | several, by bucket (§5) | content, hidden tests, workspaces, artifacts, frontend |
| Kafka | producer owns each topic (§6) | events and commands |

**One database user per service.** Run this once as the RDS master user. A Terraform `postgresql` provider or an Ansible task does it; passwords come from Secrets Manager.

```sql
CREATE ROLE submission_svc LOGIN PASSWORD :'submission_password';
CREATE DATABASE submission OWNER submission_svc;
REVOKE CONNECT ON DATABASE submission FROM PUBLIC;
-- repeat for every service; no role can connect to another service's database
```

Phase 6 hardening: split each into `<svc>_migrator` (DDL, used only by the deploy job that runs Flyway) and `<svc>_app` (DML only, used at runtime).

**Every service database also has these three tables:**

```sql
CREATE TABLE outbox (
    id           uuid PRIMARY KEY,                 -- = eventId, UUIDv7
    seq          bigint GENERATED ALWAYS AS IDENTITY,   -- the relay publishes in this order
    topic        text NOT NULL,
    msg_key      text NOT NULL,
    event_type   text NOT NULL,
    payload      jsonb NOT NULL,                   -- the full envelope (§7)
    headers      jsonb NOT NULL DEFAULT '{}',      -- traceparent, baggage
    created_at   timestamptz NOT NULL DEFAULT now(),
    published_at timestamptz
);
CREATE INDEX outbox_unpublished ON outbox (seq) WHERE published_at IS NULL;

CREATE TABLE processed_events (
    consumer     text NOT NULL,
    event_id     uuid NOT NULL,
    processed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, event_id)
);

CREATE TABLE shedlock (                            -- ShedLock JDBC provider
    name       varchar(64) PRIMARY KEY,
    lock_until timestamptz NOT NULL,
    locked_at  timestamptz NOT NULL,
    locked_by  varchar(255) NOT NULL
);
```

**Primary keys are UUIDv7.** They are time-ordered, so new rows append to the end of the index, unlike random UUIDv4. PostgreSQL 18 generates them with `uuidv7()` for SQL inserts. In Java, Hibernate 7 generates them before the insert:

```java
@Id
@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
private UUID id;
```

Generating in Java means the id is known *before* the transaction commits, so it can go into the outbox event and the S3 key in the same step ([ADR-021](10_decisions.md)).

---

## 2. PostgreSQL schemas

Migrations live in each service under `src/main/resources/db/migration` (Flyway 12.11, the version Spring Boot 4.2.1 manages). Only the important columns are shown.

### 2.1 identity

```sql
CREATE TABLE users (
    id            uuid PRIMARY KEY DEFAULT uuidv7(),
    display_name  text NOT NULL,
    email         text,                                   -- verified provider email, may be null
    avatar_url    text,
    status        text NOT NULL DEFAULT 'ACTIVE'
                  CHECK (status IN ('ACTIVE','SUSPENDED','DELETING','DELETED')),
    created_at    timestamptz NOT NULL DEFAULT now(),
    last_login_at timestamptz
);
CREATE UNIQUE INDEX users_email_uq ON users (lower(email)) WHERE email IS NOT NULL;

CREATE TABLE user_identities (
    provider  text NOT NULL CHECK (provider IN ('github','google')),
    subject   text NOT NULL,                              -- the provider's stable id, never the email
    user_id   uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    linked_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, subject)
);

CREATE TABLE user_roles (
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role    text NOT NULL CHECK (role IN ('CANDIDATE','AUTHOR','REVIEWER','ORG_ADMIN','ADMIN')),
    PRIMARY KEY (user_id, role)
);
CREATE TABLE audit_log (                                  -- a trigger refuses changes and deletion (ADR-035)
    id       uuid PRIMARY KEY,                            -- the id of the AuditRecorded event
    at       timestamptz NOT NULL,
    service  text NOT NULL,
    actor_id uuid NOT NULL,
    action   text NOT NULL,                               -- for example RECORDING_VIEWED
    target   text NOT NULL,                               -- for example session/01938a6e-...
    reason   text,
    details  jsonb NOT NULL DEFAULT '{}'
);
-- plus the Spring Authorization Server JDBC tables (oauth2_registered_client,
-- oauth2_authorization, oauth2_authorization_consent) from its schema scripts
```

### 2.2 challenge

```sql
CREATE TABLE stack_profiles (
    id                   text PRIMARY KEY,                -- 'java-spring-maven@2'
    family               text NOT NULL,                   -- 'java-spring-maven'
    image_digest         text NOT NULL,                   -- '<account>.dkr.ecr...@sha256:...'
    reservation_mb       int  NOT NULL,
    limit_mb             int  NOT NULL,
    visible_test_command text NOT NULL,
    status               text NOT NULL CHECK (status IN ('ACTIVE','DEPRECATED'))
);

CREATE TABLE challenges (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    slug            text NOT NULL UNIQUE,
    title           text NOT NULL,
    difficulty      text NOT NULL CHECK (difficulty IN ('EASY','MEDIUM','HARD')),
    tags            text[] NOT NULL DEFAULT '{}',
    status          text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','PUBLISHED','RETIRED')),
    current_version int,
    created_by      uuid NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX challenges_tags ON challenges USING gin (tags);

CREATE TABLE challenge_versions (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    challenge_id       uuid NOT NULL REFERENCES challenges(id),
    version            int  NOT NULL,
    status             text NOT NULL CHECK (status IN ('VALIDATED','PUBLISHED','RETIRED')),
    manifest           jsonb NOT NULL,                    -- normalized challenge.config.json
    ticket_key         text NOT NULL,                     -- S3 key of ticket.md
    time_limit_minutes int  NOT NULL CHECK (time_limit_minutes BETWEEN 10 AND 480),
    ai_policy          text NOT NULL CHECK (ai_policy IN ('OFF','CONCEPTS','HINTS','FULL')),
    source_commit      char(40) NOT NULL,                 -- commit in the challenges repo
    published_at       timestamptz,
    content_hash       char(64),                          -- of everything that candidates can see
    UNIQUE (challenge_id, version),
    UNIQUE (challenge_id, content_hash)
);

CREATE TABLE challenge_stacks (
    version_id           uuid NOT NULL REFERENCES challenge_versions(id),
    stack_profile        text NOT NULL REFERENCES stack_profiles(id),
    starter_key          text NOT NULL,
    starter_sha256       char(64) NOT NULL,
    starter_manifest_key text,                            -- per-file hashes (autosave "src: starter"), Phase 3
    grading_mode         text NOT NULL CHECK (grading_mode IN ('IN_PROCESS','BLACK_BOX','BOTH')),
    editable             text[] NOT NULL,
    deny                 text[] NOT NULL,
    PRIMARY KEY (version_id, stack_profile)
);

CREATE TABLE grader_revisions (
    version_id            uuid NOT NULL REFERENCES challenge_versions(id),
    revision              int  NOT NULL,
    hidden_tests_key      text NOT NULL,                  -- key in the KMS-protected hidden bucket
    hidden_tests_sha256   char(64) NOT NULL,
    expected_tests        jsonb NOT NULL,                 -- per stack: the tests that the validation gate found
    scoring               jsonb NOT NULL,                 -- categories, rules, canaries, names
    validation_report_key text NOT NULL,
    reason                text NOT NULL,
    created_by            uuid NOT NULL,
    created_at            timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (version_id, revision)
);
```

### 2.3 assessment

```sql
CREATE TABLE contests (
    id               uuid PRIMARY KEY DEFAULT uuidv7(),
    slug             text NOT NULL UNIQUE,
    title            text NOT NULL,
    starts_at        timestamptz NOT NULL,
    ends_at          timestamptz NOT NULL,
    freeze_at        timestamptz,                           -- usually ends_at - 30 min
    status           text NOT NULL CHECK (status IN
                     ('SCHEDULED','RUNNING','FROZEN','ENDED','FINALIZED','CANCELLED')),
    max_participants int,
    accepted_submissions int NOT NULL DEFAULT 0,            -- leaderboard-service waits for as many results
    closed_at        timestamptz,                           -- since then, no session is open
    created_by       uuid NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at)
);

CREATE TABLE contest_problems (
    contest_id           uuid NOT NULL REFERENCES contests(id),
    challenge_version_id uuid NOT NULL,                     -- fixed (ADR-034)
    challenge_slug       text NOT NULL,
    title                text NOT NULL,
    stacks               text[] NOT NULL,
    label                text NOT NULL,                     -- 'A', 'B', ...
    points               int  NOT NULL,
    PRIMARY KEY (contest_id, challenge_version_id)
);

CREATE TABLE contest_registrations (
    contest_id    uuid NOT NULL REFERENCES contests(id),
    user_id       uuid NOT NULL,
    registered_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (contest_id, user_id)
);

CREATE TABLE sessions (
    id                   uuid PRIMARY KEY DEFAULT uuidv7(),
    user_id              uuid NOT NULL,
    mode                 text NOT NULL CHECK (mode IN ('PRACTICE','TIMED','CONTEST','ASSESSMENT')),
    contest_id           uuid REFERENCES contests(id),
    contest_slug         text,                              -- only for the link back
    challenge_slug       text NOT NULL,                     -- only for showing lists
    challenge_version_id uuid NOT NULL,
    stack_profile        text NOT NULL,
    status               text NOT NULL CHECK (status IN
                         ('PROVISIONING','ACTIVE','SUBMITTING','EXPIRING','COMPLETED','FAILED','ABANDONED')),
    failure_reason       text,                              -- for example IMAGE_NOT_AVAILABLE
    time_limit_seconds   int,                               -- null = untimed practice
    started_at           timestamptz,                       -- set at SandboxReady
    deadline_at          timestamptz,                       -- least(start + limit, contest end) + credit
    time_credit_seconds  int NOT NULL DEFAULT 0,            -- platform downtime given back
    sandbox_lost_at      timestamptz,                       -- the clock stands still since then (02 §8.8)
    ended_at             timestamptz,
    ai_policy            text NOT NULL,                     -- copied from the version at start
    rules_accepted_at    timestamptz,
    submission_permit    uuid,                              -- who may make the final submission
    submitting_since     timestamptz,
    idempotency_key      uuid,
    version              int  NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now()
);
-- at most one open session per user per challenge version per contest (FR-6)
CREATE UNIQUE INDEX sessions_one_open
    ON sessions (user_id, challenge_version_id, contest_id) NULLS NOT DISTINCT
    WHERE status IN ('PROVISIONING','ACTIVE','SUBMITTING','EXPIRING');
CREATE INDEX sessions_due  ON sessions (deadline_at) WHERE status = 'ACTIVE';   -- expiry job
CREATE INDEX sessions_waiting ON sessions (created_at) WHERE status = 'PROVISIONING';   -- gives up after 3 min
CREATE INDEX sessions_user ON sessions (user_id, id DESC);
CREATE INDEX sessions_submitting ON sessions (submitting_since) WHERE status = 'SUBMITTING';  -- forgotten permits
CREATE UNIQUE INDEX sessions_idem ON sessions (user_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
```

`NULLS NOT DISTINCT` (PostgreSQL 15+) makes two practice sessions with `contest_id = NULL` count as duplicates. Without it, NULLs are always distinct and the index would allow any number of them.

### 2.4 workspace

```sql
CREATE TABLE nodes (
    id                text PRIMARY KEY,                     -- EC2 instance id
    az                text NOT NULL,
    agent_url         text NOT NULL,                        -- https://10.20.21.14:7070
    state             text NOT NULL CHECK (state IN ('ACTIVE','FULL','DRAINING','DOWN')),
    capacity_mb       int  NOT NULL,
    reserved_mb       int  NOT NULL DEFAULT 0,
    used_mb           int,                                  -- from heartbeats
    images            text[] NOT NULL DEFAULT '{}',
    last_heartbeat_at timestamptz,
    CHECK (reserved_mb BETWEEN 0 AND capacity_mb)
);

CREATE TABLE sandboxes (
    id                uuid PRIMARY KEY DEFAULT uuidv7(),
    session_id        uuid,                                 -- null while WARM
    user_id           uuid,
    stack_profile     text NOT NULL,
    image_digest      text NOT NULL,
    starter_key       text,                                 -- S3 key of the starter files; null while WARM
    starter_sha256    char(64),
    node_id           text REFERENCES nodes(id),
    container_id      text,
    state             text NOT NULL CHECK (state IN ('WARM','CREATING','HYDRATING','READY','SUSPENDING',
                                     'SUSPENDED','LOST','DESTROYING','DESTROYED','FAILED')),
    reserved_mb       int  NOT NULL,
    limit_mb          int  NOT NULL,
    next_attempt_at   timestamptz NOT NULL DEFAULT now(),   -- when a worker may work on it
    provisioning_since timestamptz NOT NULL DEFAULT now(),
    state_changed_at  timestamptz NOT NULL DEFAULT now(),
    last_activity_at  timestamptz,
    last_manifest_key text,                                 -- latest autosave
    last_autosave_at  timestamptz,
    failure_reason    text,
    visible_test_command text,                              -- copied from the stack profile at session start
    practice          boolean NOT NULL DEFAULT false,       -- may be suspended
    continued         boolean NOT NULL DEFAULT false,       -- not the first sandbox of its session (ADR-033)
    lost_at           timestamptz,                          -- its work is being moved from a lost host
    moved_at          timestamptz,                          -- when that was done
    moved_saved_at    timestamptz,                          -- with the autosave of this moment
    version           int  NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX sandboxes_one_live_per_session ON sandboxes (session_id)
    WHERE session_id IS NOT NULL AND state NOT IN ('DESTROYING','DESTROYED','FAILED','LOST');
CREATE INDEX sandboxes_on_node ON sandboxes (node_id) WHERE state NOT IN ('DESTROYED','FAILED','LOST');
CREATE INDEX sandboxes_to_do ON sandboxes (next_attempt_at)
    WHERE state IN ('CREATING','HYDRATING','SUSPENDING','DESTROYING');
CREATE INDEX sandboxes_warm ON sandboxes (stack_profile, created_at) WHERE session_id IS NULL AND state = 'WARM';

CREATE TABLE warm_pools (                                   -- each stack profile that was used once
    stack_profile text PRIMARY KEY,
    image_digest  text NOT NULL,
    reserved_mb   int  NOT NULL,
    limit_mb      int  NOT NULL,
    target        int  NOT NULL DEFAULT 0 CHECK (target BETWEEN 0 AND 20)
);

CREATE TABLE snapshot_requests (
    request_id   uuid PRIMARY KEY,                          -- = submissionId: makes snapshots idempotent
    sandbox_id   uuid NOT NULL REFERENCES sandboxes(id),
    purpose      text NOT NULL CHECK (purpose IN ('SUBMISSION','SUSPEND')),
    status       text NOT NULL CHECK (status IN ('RUNNING','DONE','FAILED')),
    s3_key       text,
    sha256       char(64),
    bytes        bigint,
    file_count   int,
    created_at   timestamptz NOT NULL DEFAULT now(),
    completed_at timestamptz
);
```

### 2.5 submission

```sql
CREATE TABLE submissions (
    id                   uuid PRIMARY KEY,                  -- UUIDv7 generated in Java before the snapshot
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
    result_attempt       int,                               -- the result that counts now (ADR-035)
    first_attempt        int NOT NULL DEFAULT 1,            -- of this round; a re-grade begins a new one
    next_attempt_at      timestamptz,                       -- when the reconciler has to look at it
    grader_revision      int,
    score                numeric(6,2),
    max_score            numeric(6,2),
    category_scores      jsonb,                             -- {"correctness": {"score": 50.0, "max": 60}, ...}
    ignored_files        text[] NOT NULL DEFAULT '{}',      -- changes that were not graded
    integrity_flags      text[] NOT NULL DEFAULT '{}',
    submitted_at         timestamptz NOT NULL DEFAULT now(),
    graded_at            timestamptz,
    version              int NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX one_final_per_session ON submissions (session_id)
    WHERE kind = 'FINAL' AND status <> 'REJECTED';                     -- a rejected one was never accepted
CREATE UNIQUE INDEX submissions_idem ON submissions (user_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX submissions_session ON submissions (session_id, id DESC);
CREATE INDEX submissions_due ON submissions (next_attempt_at)
    WHERE status IN ('SNAPSHOTTING','QUEUED','RUNNING');               -- saga reconciler

CREATE TABLE grading_attempts (
    submission_id   uuid NOT NULL REFERENCES submissions(id),
    attempt         int  NOT NULL,
    grader_revision int  NOT NULL,
    job             jsonb NOT NULL,                         -- the event, to send it again
    expected_tests  jsonb NOT NULL,                         -- the rules of this revision, for the score
    categories      jsonb NOT NULL,
    build_log       text,                                   -- of the candidate's own code; they may see it
    outcome         text CHECK (outcome IN ('COMPLETED','BUILD_FAILED','BUILD_TIMEOUT','HIDDEN_COMPILE_FAILED',
                                'APP_START_TIMEOUT','JOB_TIMEOUT','INFRA_FAILED')),
    grader_host     text,
    image_digest    text,
    worker_version  text,
    log_key         text,                                   -- reviewers only
    score           numeric(6,2),
    max_score       numeric(6,2),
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
    duration_ms   int,
    message       text,                                     -- returned to candidates only for VISIBLE
    PRIMARY KEY (submission_id, attempt, test_id),
    FOREIGN KEY (submission_id, attempt) REFERENCES grading_attempts (submission_id, attempt)
);

CREATE TABLE regrades (
    id                   uuid PRIMARY KEY,                  -- the Idempotency-Key
    challenge_version_id uuid,                              -- null for a single submission
    reason               text NOT NULL,
    requested_by         uuid NOT NULL,
    requested_at         timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE regrade_items (
    regrade_id    uuid NOT NULL REFERENCES regrades(id),
    submission_id uuid NOT NULL REFERENCES submissions(id),
    status        text NOT NULL CHECK (status IN ('WAITING','RUNNING','DONE','FAILED')),
    from_revision int, to_revision int,
    score_before  numeric(6,2), score_after numeric(6,2),
    finished_at   timestamptz,
    PRIMARY KEY (regrade_id, submission_id)
);
CREATE TABLE submission_fingerprints (                      -- winnowing, for similar code in a contest
    submission_id uuid PRIMARY KEY REFERENCES submissions(id),
    hashes        bigint[] NOT NULL
);
```

### 2.6 leaderboard, notification, ai

```sql
-- leaderboard: PostgreSQL is the source of truth; Redis is a fast, rebuildable view
CREATE TABLE contest_submissions (                          -- every accepted submission, not only the best
    submission_id        uuid PRIMARY KEY,
    contest_id           uuid NOT NULL,
    user_id              uuid NOT NULL,
    challenge_version_id uuid NOT NULL,
    submitted_at         timestamptz NOT NULL,
    state                text NOT NULL DEFAULT 'WAITING',   -- WAITING, GRADED, FAILED
    score                numeric(6,2),
    max_score            numeric(6,2)
);
CREATE TABLE contest_results (                              -- from ContestClosed
    contest_id uuid PRIMARY KEY, expected_submissions int NOT NULL,
    closed_at timestamptz NOT NULL DEFAULT now(), finalized_at timestamptz
);
-- plus copies from events: contests, contest_problems, players (names)
CREATE TABLE final_standings (
    contest_id uuid NOT NULL, user_id uuid NOT NULL,
    rank int NOT NULL, points numeric(8,2) NOT NULL, penalty_seconds int NOT NULL,
    PRIMARY KEY (contest_id, user_id)
);

-- notification
CREATE TABLE notifications (
    id uuid PRIMARY KEY, user_id uuid NOT NULL, type text NOT NULL,
    payload jsonb NOT NULL, read_at timestamptz, created_at timestamptz NOT NULL DEFAULT now(),
    email_state text NOT NULL,                              -- NONE, DUE, SENT, FAILED
    email_attempts int NOT NULL DEFAULT 0, email_next_at timestamptz NOT NULL DEFAULT now()
);
-- plus contests and contest_registrations (with reminded_at) from events, for the reminder 15 minutes before
CREATE INDEX notifications_user ON notifications (user_id, id DESC);
CREATE TABLE user_contacts (                                -- read model from identity.user-events.v1
    user_id uuid PRIMARY KEY, email text, display_name text NOT NULL, updated_at timestamptz NOT NULL
);
CREATE TABLE notification_preferences (
    user_id uuid PRIMARY KEY, email_enabled boolean NOT NULL DEFAULT true,
    types_disabled text[] NOT NULL DEFAULT '{}'
);

-- ai
CREATE TABLE ai_conversations (
    session_id uuid PRIMARY KEY, user_id uuid NOT NULL,
    questions int NOT NULL DEFAULT 0,                       -- used ones, at most 30
    answering_until timestamptz,                            -- one answer at a time
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE ai_messages (                                  -- full transcript for reviewers, append-only
    id uuid PRIMARY KEY DEFAULT uuidv7(), session_id uuid NOT NULL, user_id uuid NOT NULL,
    role text NOT NULL CHECK (role IN ('USER','ASSISTANT','TOOL')), content text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE ai_usage (
    id uuid PRIMARY KEY DEFAULT uuidv7(), session_id uuid NOT NULL, user_id uuid NOT NULL,
    model text NOT NULL, input_tokens int NOT NULL, output_tokens int NOT NULL,
    cost_microusd bigint NOT NULL DEFAULT 0,                -- cache_read_tokens comes with a paid model
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ai_usage_user_time ON ai_usage (user_id, created_at);
```

---

## 3. MongoDB: activity events

Activity is append-only, high-volume and read as a timeline. That is a good fit for MongoDB's **bucket pattern**: one document per session per minute, holding an array of events. One write per batch, one read per minute of playback, and far fewer documents than one per event.

```js
// collection activity_buckets: one document per (session, minute, part)
{
  _id: ObjectId("..."),
  sessionId: UUID("01938a6e-..."),
  minute: ISODate("2027-03-14T10:42:00Z"),    // of the first event; a batch is never split
  part: 0,                                    // a full bucket (500 events or 3 MB) continues in part 1
  count: 37, bytes: 8120,
  batches: [ UUID("...") ],                   // a batch that arrives twice is stored once
  events: [
    { t: ISODate("2027-03-14T10:42:01.000Z"), type: "SNAPSHOT", file: "src/main/java/.../TransferService.java", text: "..." },
    { t: ISODate("2027-03-14T10:42:03.120Z"), type: "EDIT", file: "src/main/java/.../TransferService.java",
      ops: [ { from: 812, len: 0, text: "synchronized " } ], pasted: true },   // pasted only if true
    { t: ISODate("..."), type: "CLOSE", file: "..." },
    { t: ISODate("..."), type: "HIDDEN" },    // left the page; VISIBLE: came back
    { t: ISODate("..."), type: "GAP", data: { seconds: "30" } },
    { t: ISODate("..."), type: "TERMINAL", text: "mvn -o test", data: { terminal: "1" } },
    { t: ISODate("..."), type: "TESTS", data: { outcome: "FINISHED", passed: "7", failed: "2" } }
  ],
  expireAt: ISODate("2027-09-10T00:00:00Z")   // retention depends on the session mode
}
```

```js
db.activity_buckets.createIndex({ sessionId: 1, minute: 1, part: 1 }, { unique: true })
db.activity_buckets.createIndex({ expireAt: 1 }, { expireAfterSeconds: 0 })   // TTL index deletes old buckets
```

Writes come from the Kafka consumer as upserts (`$push` with `$each`, `$inc count`, `$setOnInsert` for `expireAt`), using `MongoTemplate.upsert`. Retention: contests 180 days, timed sessions 365 days. Practice is not recorded. Two small collections hold copies from events: `recorded_sessions` (person, challenge, contest, times) and `people` (names).

**Playback** rebuilds the open files at any moment: the nearest earlier `SNAPSHOT` of a file, plus the `EDIT` operations after it ([ADR-035](10_decisions.md)). This is the same idea as a database's checkpoint plus its write-ahead log.

---

## 4. Redis key catalog

ElastiCache for Valkey in AWS, `valkey/valkey` locally. Valkey speaks the Redis protocol, so Spring Data Redis works unchanged.

| Key | Type | TTL | Writer → reader | Purpose |
|---|---|---|---|---|
| `rj:sessions:*` | hash | 8 h sliding | edge-gateway | Spring Session store (`spring.session.data.redis.namespace=rj:sessions`) |
| `request_rate_limiter.{key}.*` | string | automatic | edge-gateway | token bucket of the gateway's `RedisRateLimiter` |
| `ws:ticket:{ticket}` | string (JSON) | 30 s | workspace → stream-gateway (`GETDEL`) | one-time WebSocket ticket |
| `route:sbx:{sandboxId}` | hash | 24 h, written again with every ticket; deleted when the sandbox is destroyed | workspace → stream-gateway, preview-proxy | node, agent URL, container id |
| `preview:{token}` | hash | 12 h; useless without the route of its sandbox | workspace → preview-proxy | preview capability (sandbox, port, user) |
| `stream:owner:{sessionId}` | string | 30 s, renewed by the connection | stream-gateway | which browser tab controls the session (FR-14) |
| `node:cap:{nodeId}` | hash | 30 s | workspace | latest heartbeat, for fast placement reads |
| `stream:owner:{sessionId}` | string | 30 s, refreshed | stream-gateway | the connection that controls a session (FR-14) |
| `sub:events:{submissionId}` | pub/sub channel | — | submission | fan-out to whichever instance holds the SSE connection |
| `notify:user:{userId}` | pub/sub channel | — | notification | same, for the user's notification stream |
| `lb:{contestId}` | sorted set | contest end + 7 d | leaderboard | public ranking (stops changing during the freeze) |
| `lb:{contestId}:live` | sorted set | same | leaderboard | real ranking, including the freeze |
| `lb:{contestId}:page:{n}` | string (JSON) | 5 s | leaderboard | cached leaderboard pages |
| `ai:budget:{sessionId}` | hash | session end + 1 d | ai-assistant | later, with a paid model: tokens and cost used |
| `ai:daily:{userId}:{yyyymmdd}` | counter | 2 d | ai-assistant | later, with a paid model: per-user daily cap |
| `quota:cpu:{userId}:{yyyymmdd}` | counter | 2 d | workspace | sandbox CPU-minutes (abuse control, [06 §5](06_security.md)) |

**Leaderboard score encoding.** A sorted set orders by one number, but we rank by *points (higher is better)*, then *penalty (lower is better)*. Pack both into one integer:

```
score = points_x100 × 10^7 + (10^7 − 1 − penalty_seconds)
```

- `points_x100` is the total points × 100, an integer that keeps 2 decimals.
- `penalty_seconds` is the time from the contest start to each problem's best submission, plus 5 minutes per earlier non-improving attempt. A problem with 0 points costs nothing.
- The maximum is about 10^5 × 10^7 = 10^12, well below 2^53, so it is exact as a Redis double.
- `ZREVRANGE lb:{id} 0 99 WITHSCORES` gives the top 100; `ZREVRANK` gives "my rank".

If Redis is lost, `leaderboard-service` rebuilds every set from `contest_submissions`, at the latest after one minute. Until then it reads the ranking from PostgreSQL.

---

## 5. S3 layout

Bucket names must be globally unique; add your account id or a random suffix.

| Bucket | Prefix | Writer | Reader | Encryption | Lifecycle |
|---|---|---|---|---|---|
| `devassess-<env>-content` | `challenges/{slug}/ticket-{sha256}.md`, `challenges/{slug}/starter-{sha256}.tar.zst` | `challenge-cli` (publish job) | node agents, graders, challenge-service | SSE-S3 | keep |
| `devassess-<env>-hidden` | `challenges/{slug}/hidden-{sha256}.tar.zst` | publish job | **graders only** | SSE-KMS, dedicated key; the key policy allows only the grader and publisher roles | keep |
| `devassess-<env>-workspaces` | `sessions/{sessionId}/blobs/{sha256}`, `sessions/{sessionId}/manifests/{seq}.json` | node agents | node agents | SSE-S3 | expire 60 days after creation |
|  | `submissions/{submissionId}.tar.zst` | node agents | graders, submission-service (diff) | SSE-S3 | 1 year (assessments: per contract) |
| `devassess-<env>-artifacts` | `grading/{submissionId}/{attempt}/log.txt.zst`, `validation/{slug}/{key}.json`, `releases/{service}/{gitSha}.jar` | graders, Jenkins | reviewers (through services), Ansible | SSE-S3 | logs 1 year; releases 90 days |
| `devassess-<env>-frontend` | `releases/{gitSha}/...` | Jenkins | CloudFront (origin access control) | SSE-S3 | keep the last 20 releases |
| `devassess-<env>-logs` | ALB and CloudFront access logs | AWS | Athena | SSE-S3 | 90 days |

All buckets: Block Public Access on, versioning on for `content` and `hidden`, TLS-only bucket policy (`aws:SecureTransport`), no ACLs (bucket-owner-enforced).

---

## 6. Kafka topic catalog

Cluster defaults: replication factor 3, `min.insync.replicas=2`, producers with `acks=all` and idempotence on (the default in modern clients).

| Topic | Key | Partitions | Retention | Producer | Consumers (group) | Event types |
|---|---|---|---|---|---|---|
| `challenge.events.v1` | challengeId | 6 | 30 d | challenge-service | workspace-service, grader hosts (`grader-prepull-<host>`), assessment-service | `ChallengeVersionPublished`, `ChallengeVersionRetired`, `GraderRevisionAdded`, `StackProfilePublished` |
| `assessment.session-events.v1` | sessionId | 12 | 7 d | assessment-service | workspace, submission, activity, notification | `SessionCreated`, `SessionActivated`, `SessionExpired`, `SessionCompleted`, `SessionAbandoned`, `SessionFailed` |
| `assessment.contest-events.v1` | contestId | 3 | 30 d | assessment-service | leaderboard, notification, workspace (pre-warm) | `ContestScheduled`, `ContestStarted`, `ContestFrozen`, `ContestEnded`, `ContestClosed`, `ContestCancelled`, `RegistrationCreated` |
| `leaderboard.events.v1` | contestId | 3 | 30 d | leaderboard-service | assessment | `ContestFinalized` |
| `workspace.sandbox-events.v1` | sessionId | 12 | 7 d | workspace-service | assessment, activity | `SandboxReady`, `SandboxLost`, `SandboxRestored`, `SandboxSuspended`, `SandboxFailed`, `AutosaveCompleted` (`SandboxSuspended` and `AutosaveCompleted` come with activity-service) |
| `grading.jobs.v1` | submissionId | 12 | 3 d | submission-service | **share group** `graders` | `GradingJobRequested` |
| `grading.results.v1` | submissionId | 12 | 7 d | grader-worker | submission-service | `GradingStarted`, `GradingCompleted`, `GradingFailed` |
| `submission.events.v1` | sessionId | 12 | 30 d | submission-service | assessment, leaderboard, notification, activity | `SubmissionAccepted`, `SubmissionGraded`, `SubmissionRejected`, `SubmissionFailed`, `SubmissionRegraded` |
| `activity.events.v1` | sessionId | 24 | 3 d | activity-service (ingest API), stream-gateway, ai-assistant | activity-service (`activity-service-writer`) | `ActivityRecorded`, one batch of events |
| `platform.audit.v1` | actorId | 3 | 7 d | submission-service, activity-service | identity-service | `AuditRecorded` |
| `notification.commands.v1` | userId | 6 | 3 d | any service | notification-service | `SendNotification` (a command, not an event) |
| `identity.user-events.v1` | userId | 6 | 30 d | identity-service | notification, leaderboard, activity, later every service holding personal data | `UserRegistered`, `UserUpdated` (at every later sign-in), `UserDeletionRequested`, `UserDeleted` |

**Dead-letter topics** follow the pattern `<topic>.<consumer-group>.dlt`, for example `submission.events.v1.leaderboard-service.dlt`. The names are set explicitly in a `DeadLetterPublishingRecoverer` destination resolver, not left to defaults. Each consumer retries with backoff (1 s, 5 s, 25 s), then publishes to its DLT and alerts. A small admin page replays DLT records after a fix.

**Why `.v1` in the topic name?** The version changes only for a *breaking* change to the key or meaning. Ordinary additions keep the topic and bump the event's `version` field (§14).

---

## 7. Event envelope and examples

```json
{
  "eventId": "01938a6e-7f2c-7c1e-9d0a-2f6b8e4c1a77",
  "type": "SessionExpired",
  "version": 1,
  "occurredAt": "2027-03-14T11:30:10.004Z",
  "producer": "assessment-service",
  "aggregateType": "session",
  "aggregateId": "01938a6e-5b11-7f00-8c3e-0a1b2c3d4e5f",
  "data": {
    "sessionId": "01938a6e-5b11-7f00-8c3e-0a1b2c3d4e5f",
    "userId": "01938a00-0000-7000-8000-000000000001",
    "mode": "CONTEST",
    "contestId": "01938a55-...",
    "deadlineAt": "2027-03-14T11:30:00Z"
  }
}
```

A job contains everything that the grader needs, because the grader asks no other service:

```json
{
  "eventId": "...", "type": "GradingJobRequested", "version": 1, "producer": "submission-service",
  "aggregateType": "submission", "aggregateId": "01938a6e-...",
  "data": {
    "submissionId": "01938a6e-...", "attempt": 1,
    "challengeSlug": "wallet-double-spend", "stackProfile": "java-spring-maven@2", "graderRevision": 2,
    "imageDigest": "...dkr.ecr.ap-south-1.amazonaws.com/devassess-stacks/java-spring-maven@sha256:...",
    "starter": { "key": "...", "sha256": "..." },
    "archive": { "key": "submissions/01938a6e-....tar.zst", "sha256": "1ab4..." },
    "hiddenTests": { "key": "...", "sha256": "..." },
    "editable": ["src/main/**"], "deny": ["**/*.jar"],
    "commands": { "mode": "BLACK_BOX", "build": "mvn ...", "test": null, "start": "java -jar ...", "reports": null, "timeoutSeconds": 240 },
    "runnerImageDigest": "...", "app": { "port": 8080, "healthPath": "/health", "startTimeoutSeconds": 90 },
    "expectedTests": ["TransferServiceTest#movesMoney"], "canaries": ["IntegrityCanaryTest#*"]
  }
}
```

Java side, using records and Jackson 3 (`JacksonJsonSerializer` / `JacksonJsonDeserializer` in Spring Kafka 4):

```java
public record EventEnvelope<T>(UUID eventId, String type, int version, Instant occurredAt,
                               String producer, String aggregateType, UUID aggregateId, T data) {}

public record SessionExpiredV1(UUID sessionId, UUID userId, String mode, UUID challengeVersionId,
                               String stackProfile, Instant deadlineAt) {}
```

The schemas live in the `platform/event-schemas` module as JSON Schema files, one per type and version. Producers and consumers both test against them ([§14](#14-evolving-schemas-safely)).

---

## 8. REST conventions

| Topic | Rule |
|---|---|
| Base path | `/api/v1/...` (public, through the gateway); `/internal/v1/...` (service-to-service only, never routed by the gateway) |
| Format | JSON, camelCase, UUIDs as strings, timestamps ISO-8601 in UTC |
| Errors | RFC 9457 Problem Details (`application/problem+json`), plus `code` and `traceId` |
| Pagination | cursor-based: `?limit=20&cursor=...` → `{ "items": [...], "nextCursor": "..." }` |
| Custom actions | `:verb` suffix (Google API style): `POST /api/v1/sessions/{id}:end`. Spring MVC matches `@PostMapping("/{id}:end")` |
| Concurrency | `ETag` + `If-Match` on file writes and editable admin resources → `412` on conflict |
| Idempotency | `Idempotency-Key` header on non-idempotent POSTs (§11) |
| Rate limits | `429` with `Retry-After` |
| Docs | springdoc (OpenAPI 3) per service at `/v3/api-docs`, internal only |

```json
{
  "type": "https://docs.devassess.example/errors/session-not-active",
  "title": "Session is not active",
  "status": 409,
  "detail": "Session 01938a6e-… is COMPLETED, so submissions are closed.",
  "instance": "/api/v1/sessions/01938a6e-…/submissions",
  "code": "SESSION_NOT_ACTIVE",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736"
}
```

---

## 9. Public REST endpoints

All require a signed-in session (cookie) and a CSRF header on unsafe methods, unless marked *public*.

### edge-gateway
| Method | Path | Notes |
|---|---|---|
| GET | `/oauth2/authorization/rj` | start sign-in (*public*) |
| GET | `/login/oauth2/code/rj` | OAuth2 callback (*public*) |
| POST | `/logout` | end the gateway session; also revokes the refresh token |
| GET | `/api/v1/me` | current user and roles (relayed to identity-service) |

### identity-service (`auth.devassess.example` + relayed `/api/v1/me/*`)
| Method | Path | Notes |
|---|---|---|
| GET | `/.well-known/openid-configuration`, `/oauth2/jwks` | standard (*public*) |
| GET/POST | `/oauth2/authorize`, `/oauth2/token`, `/oauth2/revoke`, `/userinfo` | standard |
| GET | `/api/v1/me/export` | download my data (FR-3) |
| DELETE | `/api/v1/me` | request account deletion (FR-3) |
| PUT | `/api/v1/admin/users/{id}/roles` | ADMIN |

### challenge-service
| Method | Path | Notes |
|---|---|---|
| GET | `/api/v1/challenges?stack=&difficulty=&tag=&cursor=&limit=` | catalog (*public* in Phase 0) |
| GET | `/api/v1/challenges/{slug}` | details, time limit, AI policy, and per stack the `editable` and `deny` patterns (padlocks in the file tree) |
| GET | `/api/v1/challenges/{slug}/versions/{v}/ticket` | `text/markdown`; `404 TICKET_NOT_FOUND` if the challenge has no files yet |
| POST | `/api/v1/admin/challenge-versions/{id}:retire` | AUTHOR |

Publishing uses internal endpoints (§13).

### assessment-service
| Method | Path | Notes |
|---|---|---|
| POST | `/api/v1/sessions` | start `{challengeSlug, stackProfile, mode, contestId?, rulesAccepted?}`; `Idempotency-Key`; `422 RULES_NOT_ACCEPTED` for timed sessions and contests |
| GET | `/api/v1/sessions/{id}` | status, `deadlineAt`, `serverTime` |
| POST | `/api/v1/sessions/{id}:end` | ends a practice session; the others end with their submission (`409`) |
| GET | `/api/v1/me/sessions?cursor=` | my sessions |
| GET | `/api/v1/contests`, `/api/v1/contests/{slug}` | contests; the problems only after the start (admins: always) |
| POST | `/api/v1/contests/{slug}/registrations` | register, only before the start; twice is the same as once |
| POST | `/api/v1/admin/contests`, `/api/v1/admin/contests/{slug}:cancel` | ADMIN; cancel only before the start |

### workspace-service
| Method | Path | Notes |
|---|---|---|
| GET | `/api/v1/sessions/{id}/workspace` | sandbox id and state, last autosave; `moving`, `movedAt` and `movedSavedAt` after a host failure |
| GET | `/api/v1/sessions/{id}/tree` | file tree with hashes; `change` is `NEW`, `MODIFIED` or null |
| GET | `/api/v1/sessions/{id}/files/{path}` | returns `ETag` = content hash |
| PUT | `/api/v1/sessions/{id}/files/{path}` | `If-Match` required for existing files |
| DELETE | `/api/v1/sessions/{id}/files/{path}` | |
| POST | `/api/v1/sessions/{id}/files:move` | `{from, to}` |
| POST | `/api/v1/sessions/{id}/visible-tests:run` | `202 {runId}`; output over the WebSocket |
| POST | `/api/v1/sessions/{id}/stream-tickets` | `{ticket, url, expiresIn: 30}` |
| POST | `/api/v1/sessions/{id}/previews` | `{port}` (1024–65535) → `{url}` |
| POST | `/api/v1/sessions/{id}/workspace:resume` | a suspended workspace comes back |
| POST | `/api/v1/sessions/{id}/workspace:reset` | back to the starter (FR-13); the page asks first |
| GET | `/api/v1/sessions/{id}/changes` | files that differ from the starter |
| GET | `/api/v1/sessions/{id}/starter/{path}` | the original of one file |
| GET | `/api/v1/admin/nodes`, `/api/v1/admin/sandboxes?state=` | ADMIN console |
| POST | `/api/v1/admin/sandboxes/{id}:kill` | ADMIN; the session fails with `ENDED_BY_ADMIN` |
| GET | `/api/v1/admin/warm-pools` | ADMIN |
| PUT | `/api/v1/admin/warm-pools/{stackProfile}` | ADMIN, `{target}` (0–20) |

### submission-service
| Method | Path | Notes |
|---|---|---|
| POST | `/api/v1/sessions/{id}/submissions` | `{kind}` (`MANUAL` for practice, `FINAL` for the others), `Idempotency-Key` (a UUID) required → `202`; `503 SUBMISSION_DELAYED`: not stored yet, repeat with the same key; `429 TOO_MANY_SUBMISSIONS` with 3 unfinished ones |
| GET | `/api/v1/sessions/{id}/submissions` | list |
| GET | `/api/v1/submissions/{id}` | status and results, filtered by visibility ([04 §10](04_grading_engine.md)) |
| GET | `/api/v1/submissions/{id}/events` | SSE progress (§12) |
| GET | `/api/v1/submissions/{id}/diff` | unified diff against the starter (owner, reviewer) |
| GET | `/api/v1/admin/grading-queue` | ADMIN, numbers of waiting, running and failed jobs |
| POST | `/api/v1/admin/submissions/{id}:regrade` | ADMIN, `{reason}`, `Idempotency-Key` → `202`; `409 CANNOT_REGRADE` |
| GET | `/api/v1/admin/graded-versions` | ADMIN, challenge versions with submissions, and if newer hidden tests exist |
| GET / POST | `/api/v1/admin/regrades` | ADMIN, history / `{challengeVersionId, reason}`, `Idempotency-Key` → `202`; `409 NOTHING_TO_REGRADE` |
| GET | `/api/v1/admin/regrades/{id}` | ADMIN, each submission with its score before and after |
| GET | `/api/v1/review/results?session=` | ADMIN, best results of up to 100 sessions |
| GET | `/api/v1/review/sessions/{id}/submissions` | ADMIN, with integrity flags and similar submissions |
| GET | `/api/v1/review/submissions/{id}` | ADMIN, audited: all tests with messages, attempts, re-grades |
| GET | `/api/v1/review/submissions/{id}/changes` | ADMIN, audited: each changed file before and after |

### leaderboard, activity, ai-assistant, notification
| Method | Path | Notes |
|---|---|---|
| GET | `/api/v1/contests/{slug}/leaderboard?page=` | cached 5 s, `ETag` |
| GET | `/api/v1/contests/{slug}/leaderboard/me` | my rank and neighbours |
| POST | `/api/v1/sessions/{id}/activity:batch` | `{id, events}`, up to 200 events and 900 KB, sent every 5 s by the IDE → `202`; `409 NOT_RECORDED`, `410 SESSION_OVER`, `413` |
| GET | `/api/v1/review/sessions?contest=&before=`, `/api/v1/review/sessions/{id}` | ADMIN, recorded sessions, 50 per page |
| GET | `/api/v1/review/sessions/{id}/timeline?cursor=` | ADMIN, audited, 60 buckets per page |
| GET | `/api/v1/review/sessions/{id}/integrity` | ADMIN, signals ([06 §12](06_security.md)) |
| POST | `/api/v1/sessions/{id}/assistant/messages` | `{text}`, up to 2000 characters. SSE: `reading`, `text`, `done`. `403 TUTOR_OFF`, `409 SESSION_NOT_ACTIVE` or `STILL_ANSWERING`, `429 TOO_MANY_QUESTIONS` or `NO_QUESTIONS_LEFT` |
| GET | `/api/v1/sessions/{id}/assistant/messages` | owner: `{policy, left, messages}` |
| GET | `/api/v1/review/sessions/{id}/assistant/messages` | ADMIN, audited |
| GET | `/api/v1/me/notifications?cursor=` | |
| POST | `/api/v1/me/notifications/{id}:read`, `/api/v1/me/notifications:readAll` | |
| GET | `/api/v1/me/notifications/stream` | SSE: `unread` with the number of unread ones; the page then loads the list |
| GET / PUT | `/api/v1/me/notification-preferences` | |

---

## 10. WebSocket protocol (`wss://ws.devassess.example/v1/stream`)

**Handshake:**
1. Get a ticket over REST (cookie-authenticated).
2. Connect. `stream-gateway` checks that `Origin` is `https://app.devassess.example`.
3. Send `{"type":"auth","ticket":"..."}` as the first frame within 5 s. The ticket is single-use (`GETDEL`) and names the session.

Why not send the cookie? The WebSocket host (`ws.`) differs from the app host, so the host-only session cookie is not sent there. A ticket in the first message also keeps credentials out of URLs and access logs.

**Text frames (JSON):**

| Direction | `type` | Fields |
|---|---|---|
| → | `auth` | `ticket` |
| ← | `ready` | `sessionId`, `sandboxState`, `serverTime`; `deadlineAt` comes with contests (Phase 5) |
| → | `term.open` | `termId`, `cols`, `rows` |
| → | `term.resize` | `termId`, `cols`, `rows` |
| → | `term.close` | `termId` |
| ← | `term.exit` | `termId`, `code` |
| ← | `files.changed` | `paths[]`, `hashes{}` (a path without a hash was deleted) |
| ← | `test.output` | `runId`, `chunk`; `replay: true` when it repeats all output so far for a new connection |
| ← | `test.result` | `runId`, `outcome` (`FINISHED`, `TIMEOUT`, …), `passed`, `failed`, `tests[]` with `suite`, `name`, `status`, `message`, `durationMs` |
| ← | `sandbox.state` | `state`, `message` (e.g. `RESTORED` after host failure) |
| ← | `session.deadline` | `deadlineAt`, `serverTime` (sent on change, such as a time credit) |
| ↔ | `ping` / `pong` | `ts` (every 20 s; ALB idle timeout is set higher) |
| ← | `error` | `code`, `message` |

**Binary frames** carry terminal bytes: `[1 byte channel = 0x01][2 bytes termId, big-endian][payload]`. Binary frames avoid JSON-escaping every keystroke and output chunk.

**Close codes.** The browser decides by the code what to do next:

| Code | Meaning | Browser |
|---|---|---|
| `4401` | the ticket is unknown, used or too old | gets a new ticket and connects again |
| `4408` | no ticket within 5 s, or no message for 60 s | connects again |
| `4409` | another tab took control (FR-14) | stops, and offers to take control back |
| `4410` | the sandbox does not exist any more | asks for the state of the session |
| `4503` | the node agent cannot be reached | connects again, more slowly each time |

---

## 11. Idempotency

Networks fail *after* the server did the work: the response is lost, the client retries, and you get two submissions. The `Idempotency-Key` header (an IETF HTTP API working-group draft) solves this. The client generates a UUID per user action and reuses it for retries of *that* action.

```mermaid
flowchart TB
    R[POST with Idempotency-Key k] --> F{"row with (user, k)?"}
    F -->|no| DO["do the work, and insert the row<br/>unique (user_id, idempotency_key)"]
    DO -->|inserted| RESP[respond]
    DO -->|somebody was faster| F
    F -->|"yes, same request"| NOW[return its current state]
    F -->|"yes, other request"| C422[422 IDEMPOTENCY_KEY_REUSED]
```

- Required on `POST /sessions/{id}/submissions`, later on admin re-grades. Optional on `POST /sessions`.
- The unique index in **PostgreSQL** decides, in the same transaction as the work ([ADR-030](10_decisions.md)). `one_final_per_session` protects final submissions a second time.
- After a 5xx or no answer, the client repeats the request with the same key. After a 4xx, nothing was stored, and the next try uses a new key.

---

## 12. Server-Sent Events

SSE is plain HTTP that the server keeps open and writes `event:` / `data:` lines to. It is simpler than WebSocket for one-way updates, works through the gateway and CloudFront, and reconnects automatically in the browser (`EventSource`).

```
GET /api/v1/submissions/0193…/events
Accept: text/event-stream

event: status
data: {"status":"QUEUED","phase":null}

event: status
data: {"status":"RUNNING","phase":"tests"}

: keep-alive

event: graded
data: {"status":"GRADED","score":98.0,"maxScore":100.0,"categories":{"correctness":{"score":60.0,"max":60}}}
```

- **State-based, not log-based.** On every (re)connect the server first sends the *current* state, so a missed event never matters.
- **Keep-alive comments** every 15 s keep proxies from closing idle streams. CloudFront's origin read timeout is 30 s by default.
- **Fan-out across instances:** the instance that processes a result publishes to Redis `sub:events:{id}`, and the instance holding the browser's SSE connection forwards it.

---

## 13. Internal APIs (service-to-service)

| Caller → callee | Method + path | Scope | Purpose |
|---|---|---|---|
| submission → assessment | `POST /internal/v1/sessions/{id}/submission-permits` | `assessment.permits` | permission to submit; FINAL moves the session to `SUBMITTING` |
| submission → assessment | `POST /internal/v1/sessions/{id}/submission-permits/{permitId}:release` | `assessment.permits` | compensation: back to `ACTIVE` |
| submission → workspace | `POST /internal/v1/sandboxes/by-session/{sessionId}/snapshots` | `workspace.snapshots` | create the submission archive (idempotent by `requestId`) |
| submission → challenge | `GET /internal/v1/challenge-versions/{id}/grading?stack=` | `challenge.read` | files, images, commands, expected tests and scoring of the latest grader revision |
| challenge-cli → challenge | `PUT /internal/v1/stack-profiles/{id}` | `challenge.publish` | image, memory and test command of a stack |
| challenge-cli → challenge | `POST /internal/v1/challenges/{slug}/versions` | `challenge.publish` | register validated content: a new version, or only a new grader revision |
| challenge-cli → challenge | `POST /internal/v1/challenge-versions/{id}:publish` | `challenge.publish` | show it in the catalog |
| ai-assistant → workspace | `GET /internal/v1/sandboxes/by-session/{sessionId}/file?path=`, `.../tree` | `workspace.read` | the assistant's read-only tools |
| ai-assistant → assessment | `GET /internal/v1/sessions/{id}` | `assessment.read` | owner, status and policy of a session |
| ai-assistant → challenge | `GET /internal/v1/challenge-versions/{id}/ticket` | `challenge.read` | the task, for hints |
| assessment → challenge | `GET /internal/v1/challenges/{slug}` | `challenge.read` | current version, title and stacks, when a contest is created |
| assessment → challenge | `GET /internal/v1/challenge-versions/{id}/stacks/{stackProfile}` | `challenge.read` | like the next one, for the fixed version of a contest |
| assessment → challenge | `GET /internal/v1/challenges/{slug}/stacks/{stackProfile}` | `challenge.read` | everything needed to start a session: version id, time limit, AI policy, image, starter files, memory |
| node agent → workspace | `POST /internal/v1/nodes/{nodeId}/heartbeats` | mTLS on port 8483; certificate name = `nodeId` | capacity, sandboxes, activity, autosaves |
| workspace / stream-gateway / preview-proxy → node agent | see [03 §16](03_sandbox_runtime.md) | mTLS | runtime commands |

---

## 14. Evolving schemas safely

**Database (Flyway, expand and contract).** Deployments are rolling, so old and new code run against the same schema for a few minutes. Every migration must work with **both** versions:

1. *Expand*: add the new column as nullable (or with a default). Deploy code that writes both the old and new columns.
2. Backfill in batches.
3. Switch reads to the new column. Deploy.
4. *Contract*: drop the old column in a **later** release.

Never rename or drop a column in the same release that stops using it.

**Events.**

| Change | Allowed in place? | How |
|---|---|---|
| Add an optional field | ✅ | consumers ignore unknown fields (Jackson `FAIL_ON_UNKNOWN_PROPERTIES=false`) |
| Add a new event type | ✅ | consumers skip types they don't know |
| Rename or remove a field, change its type | ❌ | publish `version: 2` alongside `version: 1` until every consumer has moved |
| Change the key or the meaning of the topic | ❌ | new topic `*.v2`, dual-publish, then migrate consumers |

**Contract tests** in CI keep producers and consumers honest:
- HTTP: Spring Cloud Contract (`spring-cloud-contract-verifier` 5.0) between callers and the internal APIs.
- Events: each consumer has a test that deserializes the producer's example events from `platform/event-schemas`. A producer change that breaks a consumer fails the build.
