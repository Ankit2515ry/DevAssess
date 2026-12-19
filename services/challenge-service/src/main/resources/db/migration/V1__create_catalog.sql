-- The challenge catalog (design 05 §2.2).
-- Not here yet: grader_revisions, outbox, processed_events and shedlock. They come in Phase 2.

CREATE TABLE stack_profiles (
    id                   text PRIMARY KEY,                -- 'java-spring-maven@2'
    family               text NOT NULL,                   -- 'java-spring-maven'
    image_digest         text NOT NULL,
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
    source_commit      char(40) NOT NULL,                 -- commit in the challenges repository
    published_at       timestamptz,
    UNIQUE (challenge_id, version)
);

CREATE TABLE challenge_stacks (
    version_id           uuid NOT NULL REFERENCES challenge_versions(id),
    stack_profile        text NOT NULL REFERENCES stack_profiles(id),
    starter_key          text NOT NULL,
    starter_sha256       char(64) NOT NULL,
    starter_manifest_key text NOT NULL,
    grading_mode         text NOT NULL CHECK (grading_mode IN ('IN_PROCESS','BLACK_BOX','BOTH')),
    editable             text[] NOT NULL,
    deny                 text[] NOT NULL,
    PRIMARY KEY (version_id, stack_profile)
);
