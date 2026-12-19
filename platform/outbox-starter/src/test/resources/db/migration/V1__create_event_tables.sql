-- Reliable events (design 02 §10, 05 §1). Every service that uses outbox-starter has these tables.

CREATE TABLE outbox (
    id           uuid PRIMARY KEY,                 -- the event id
    seq          bigint GENERATED ALWAYS AS IDENTITY,   -- the order of publishing
    topic        text NOT NULL,
    msg_key      text NOT NULL,
    event_type   text NOT NULL,
    payload      jsonb NOT NULL,                   -- the complete envelope
    headers      jsonb NOT NULL DEFAULT '{}',      -- traceparent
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

CREATE TABLE shedlock (
    name       varchar(64) PRIMARY KEY,
    lock_until timestamptz NOT NULL,
    locked_at  timestamptz NOT NULL,
    locked_by  varchar(255) NOT NULL
);
