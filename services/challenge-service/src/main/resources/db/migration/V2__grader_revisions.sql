-- Publishing from the command line (design 04 §3 and §4, design 05 §2.2).

-- Nobody reads this file yet: the autosave of Phase 3 will need it.
ALTER TABLE challenge_stacks ALTER COLUMN starter_manifest_key DROP NOT NULL;

-- Hash of everything that candidates can see. The same content is never registered twice.
ALTER TABLE challenge_versions ADD COLUMN content_hash char(64);
CREATE UNIQUE INDEX challenge_versions_content ON challenge_versions (challenge_id, content_hash);

CREATE TABLE grader_revisions (
    version_id            uuid NOT NULL REFERENCES challenge_versions(id),
    revision              int  NOT NULL,
    hidden_tests_key      text NOT NULL,                  -- in the hidden bucket, which only graders read
    hidden_tests_sha256   char(64) NOT NULL,
    expected_tests        jsonb NOT NULL,                 -- per stack: the tests that the validation found
    scoring               jsonb NOT NULL,                 -- categories, rules, canaries, names
    validation_report_key text NOT NULL,
    reason                text NOT NULL,
    created_by            uuid NOT NULL,
    created_at            timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (version_id, revision)
);
