-- The ranking of contests (design 02 §8.9, 05 §2.6, ADR-034).
-- There are no foreign keys: events of different topics can arrive in any order.

-- Copies from the events of assessment-service and identity-service
CREATE TABLE contests (
    id           uuid PRIMARY KEY,
    slug         text NOT NULL UNIQUE,
    title        text NOT NULL,
    starts_at    timestamptz NOT NULL,
    freeze_at    timestamptz,
    ends_at      timestamptz NOT NULL
);
CREATE TABLE contest_problems (
    contest_id           uuid NOT NULL,
    challenge_version_id uuid NOT NULL,
    label                text NOT NULL,
    points               int  NOT NULL,
    PRIMARY KEY (contest_id, challenge_version_id)
);
CREATE TABLE players (
    user_id      uuid PRIMARY KEY,
    display_name text NOT NULL
);

-- The end of a contest: how many submissions there must be, and when the ranking became final
CREATE TABLE contest_results (
    contest_id           uuid PRIMARY KEY,
    expected_submissions int NOT NULL,
    closed_at            timestamptz NOT NULL DEFAULT now(),
    finalized_at         timestamptz
);

-- The source of truth. Every ranking is calculated from these rows, so the order in which the
-- results arrive does not matter.
CREATE TABLE contest_submissions (
    submission_id        uuid PRIMARY KEY,
    contest_id           uuid NOT NULL,
    user_id              uuid NOT NULL,
    challenge_version_id uuid NOT NULL,
    submitted_at         timestamptz NOT NULL,
    state                text NOT NULL DEFAULT 'WAITING' CHECK (state IN ('WAITING','GRADED','FAILED')),
    score                numeric(6,2),
    max_score            numeric(6,2)
);
CREATE INDEX contest_submissions_ranking
    ON contest_submissions (contest_id, user_id, challenge_version_id, submitted_at);

CREATE TABLE final_standings (
    contest_id      uuid NOT NULL,
    user_id         uuid NOT NULL,
    rank            int NOT NULL,
    points          numeric(8,2) NOT NULL,
    penalty_seconds int NOT NULL,
    PRIMARY KEY (contest_id, user_id)
);
