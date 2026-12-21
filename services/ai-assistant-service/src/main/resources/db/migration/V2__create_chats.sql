-- The chats with the tutor (design 05 §2.6)

CREATE TABLE ai_conversations (
    session_id      uuid PRIMARY KEY,
    user_id         uuid NOT NULL,
    questions       int NOT NULL DEFAULT 0,     -- how many of the allowed ones are used
    answering_until timestamptz,                -- one answer at a time; the time frees it after a crash
    created_at      timestamptz NOT NULL DEFAULT now()
);

-- What the person saw, for reviewers. Never changed afterwards.
CREATE TABLE ai_messages (
    id         uuid PRIMARY KEY DEFAULT uuidv7(),
    session_id uuid NOT NULL REFERENCES ai_conversations (session_id),
    user_id    uuid NOT NULL,
    role       text NOT NULL CHECK (role IN ('USER', 'ASSISTANT', 'TOOL')),   -- TOOL: which file was read
    content    text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ai_messages_session ON ai_messages (session_id, id);
CREATE INDEX ai_messages_user_time ON ai_messages (user_id, created_at) WHERE role = 'USER';

CREATE TABLE ai_usage (
    id            uuid PRIMARY KEY DEFAULT uuidv7(),
    session_id    uuid NOT NULL,
    user_id       uuid NOT NULL,
    model         text NOT NULL,
    input_tokens  int NOT NULL,
    output_tokens int NOT NULL,
    cost_microusd bigint NOT NULL DEFAULT 0,    -- a model on our own computer costs nothing
    created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ai_usage_user_time ON ai_usage (user_id, created_at);
