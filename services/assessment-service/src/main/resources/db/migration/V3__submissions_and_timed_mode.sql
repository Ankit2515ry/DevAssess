-- Final submissions and timed sessions (design 02 §8.5 and §8.6).

-- Who holds the right to make the final submission, and since when. It is the Idempotency-Key of
-- the submission, so the same request can ask again after a lost answer.
ALTER TABLE sessions ADD COLUMN submission_permit uuid;
ALTER TABLE sessions ADD COLUMN submitting_since timestamptz;
CREATE INDEX sessions_submitting ON sessions (submitting_since) WHERE status = 'SUBMITTING';

-- A repeated POST /sessions returns the first session (ADR-030).
ALTER TABLE sessions ADD COLUMN idempotency_key uuid;
CREATE UNIQUE INDEX sessions_idem ON sessions (user_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
