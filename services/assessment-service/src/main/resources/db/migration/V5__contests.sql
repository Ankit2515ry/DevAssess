-- Contests (design 02 §8.9, 05 §2.3, ADR-034).

CREATE TABLE contests (
    id                   uuid PRIMARY KEY,
    slug                 text NOT NULL UNIQUE,
    title                text NOT NULL,
    starts_at            timestamptz NOT NULL,
    ends_at              timestamptz NOT NULL,
    freeze_at            timestamptz,                      -- null = the ranking is always public
    status               text NOT NULL CHECK (status IN
                         ('SCHEDULED','RUNNING','FROZEN','ENDED','FINALIZED','CANCELLED')),
    max_participants     int,
    accepted_submissions int NOT NULL DEFAULT 0,           -- leaderboard-service waits for as many results
    closed_at            timestamptz,                      -- since then, no session of the contest is open
    created_by           uuid NOT NULL,
    created_at           timestamptz NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at),
    CHECK (freeze_at > starts_at AND freeze_at < ends_at)
);
CREATE INDEX contests_unfinished ON contests (starts_at) WHERE closed_at IS NULL AND status <> 'CANCELLED';

CREATE TABLE contest_problems (
    contest_id           uuid NOT NULL REFERENCES contests(id),
    challenge_version_id uuid NOT NULL,                    -- fixed: a new version does not change the contest
    challenge_slug       text NOT NULL,
    title                text NOT NULL,
    stacks               text[] NOT NULL,
    label                text NOT NULL,                    -- 'A', 'B', ...
    points               int  NOT NULL CHECK (points > 0),
    PRIMARY KEY (contest_id, challenge_version_id),
    UNIQUE (contest_id, label)
);

CREATE TABLE contest_registrations (
    contest_id    uuid NOT NULL REFERENCES contests(id),
    user_id       uuid NOT NULL,
    registered_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (contest_id, user_id)
);
CREATE INDEX contest_registrations_user ON contest_registrations (user_id);

ALTER TABLE sessions ADD FOREIGN KEY (contest_id) REFERENCES contests(id);
ALTER TABLE sessions ADD COLUMN contest_slug text;         -- only for the link back to the contest
ALTER TABLE sessions ADD CHECK ((mode = 'CONTEST') = (contest_id IS NOT NULL));
CREATE INDEX sessions_contest ON sessions (contest_id, user_id) WHERE contest_id IS NOT NULL;
