-- Notifications on the page and by email (design 05 §2.6, ADR-034).

CREATE TABLE notifications (
    id             uuid PRIMARY KEY,                        -- UUIDv7, so it is also the order
    user_id        uuid NOT NULL,
    type           text NOT NULL,
    payload        jsonb NOT NULL,                          -- what the text needs, never the text itself
    created_at     timestamptz NOT NULL DEFAULT now(),
    read_at        timestamptz,
    email_state    text NOT NULL CHECK (email_state IN ('NONE','DUE','SENT','FAILED')),
    email_attempts int NOT NULL DEFAULT 0,
    email_next_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX notifications_user ON notifications (user_id, id DESC);
CREATE INDEX notifications_unread ON notifications (user_id) WHERE read_at IS NULL;
CREATE INDEX notifications_email ON notifications (email_next_at) WHERE email_state = 'DUE';

CREATE TABLE notification_preferences (                     -- no row = everything is on
    user_id        uuid PRIMARY KEY,
    email_enabled  boolean NOT NULL DEFAULT true,
    types_disabled text[] NOT NULL DEFAULT '{}'
);

-- Copies from the events of other services. No foreign keys: events can arrive in any order.
CREATE TABLE user_contacts (
    user_id      uuid PRIMARY KEY,
    email        text,
    display_name text NOT NULL,
    updated_at   timestamptz NOT NULL
);
CREATE TABLE contests (
    id        uuid PRIMARY KEY,
    slug      text NOT NULL,
    title     text NOT NULL,
    starts_at timestamptz NOT NULL,
    cancelled boolean NOT NULL DEFAULT false
);
CREATE INDEX contests_start ON contests (starts_at) WHERE NOT cancelled;
CREATE TABLE contest_registrations (
    contest_id  uuid NOT NULL,
    user_id     uuid NOT NULL,
    reminded_at timestamptz,
    PRIMARY KEY (contest_id, user_id)
);
