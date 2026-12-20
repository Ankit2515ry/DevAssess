-- Reviews and grading again (design 04 §14, 06 §12, ADR-035).

-- The result of each attempt stays, so the history shows what changed.
ALTER TABLE grading_attempts ADD COLUMN score numeric(6,2), ADD COLUMN max_score numeric(6,2);
UPDATE grading_attempts a SET score = s.score, max_score = s.max_score
    FROM submissions s WHERE s.id = a.submission_id AND s.current_attempt = a.attempt AND s.status = 'GRADED';

-- result_attempt: the newest attempt with a result, which is what everybody sees. While a submission is
-- graded again, and if that fails, the old result stays.
-- first_attempt: where the current round began. Each round may fail three times because of us.
ALTER TABLE submissions ADD COLUMN result_attempt int, ADD COLUMN first_attempt int NOT NULL DEFAULT 1;
UPDATE submissions SET result_attempt = current_attempt WHERE status = 'GRADED';
CREATE INDEX submissions_version ON submissions (challenge_version_id) WHERE archive_key IS NOT NULL;

CREATE TABLE regrades (
    id                   uuid PRIMARY KEY,                  -- chosen by the browser, so a second click changes nothing
    challenge_version_id uuid,                              -- null for a single submission
    reason               text NOT NULL,
    requested_by         uuid NOT NULL,
    requested_at         timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE regrade_items (
    regrade_id    uuid NOT NULL REFERENCES regrades(id),
    submission_id uuid NOT NULL REFERENCES submissions(id),
    status        text NOT NULL DEFAULT 'WAITING' CHECK (status IN ('WAITING','RUNNING','DONE','FAILED')),
    from_revision int,
    to_revision   int,
    score_before  numeric(6,2),
    score_after   numeric(6,2),
    finished_at   timestamptz,
    PRIMARY KEY (regrade_id, submission_id)
);
CREATE UNIQUE INDEX regrade_items_open ON regrade_items (submission_id) WHERE status IN ('WAITING','RUNNING');

-- Short numbers that describe the code of a contest submission, to find similar ones.
CREATE TABLE submission_fingerprints (
    submission_id uuid PRIMARY KEY REFERENCES submissions(id),
    hashes        bigint[] NOT NULL                         -- empty: too little code to compare
);
