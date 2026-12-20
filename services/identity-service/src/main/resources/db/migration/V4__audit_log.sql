-- Who used a special right, and why (design 06 §13, ADR-035). Entries come from all services.
CREATE TABLE audit_log (
    id       uuid PRIMARY KEY,                 -- the id of the event, so an entry is stored only once
    at       timestamptz NOT NULL,
    service  text NOT NULL,
    actor_id uuid NOT NULL,
    action   text NOT NULL,
    target   text NOT NULL,
    reason   text,
    details  jsonb NOT NULL DEFAULT '{}'
);
CREATE INDEX audit_log_newest ON audit_log (at DESC, id DESC);

-- A mistake in our code must not change the past either. Somebody with the password of the database
-- could still remove this trigger: against that, the entries go to S3 with a write lock on AWS.
CREATE FUNCTION audit_log_is_final() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'The audit log cannot be changed';
END $$;
CREATE TRIGGER audit_log_is_final BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION audit_log_is_final();
