-- Users and their roles (design 05 §2.1).

CREATE TABLE users (
    id            uuid PRIMARY KEY DEFAULT uuidv7(),
    display_name  text NOT NULL,
    email         text,                                   -- verified provider email, may be null
    avatar_url    text,
    status        text NOT NULL DEFAULT 'ACTIVE'
                  CHECK (status IN ('ACTIVE','SUSPENDED','DELETING','DELETED')),
    created_at    timestamptz NOT NULL DEFAULT now(),
    last_login_at timestamptz
);
CREATE UNIQUE INDEX users_email_uq ON users (lower(email)) WHERE email IS NOT NULL;

CREATE TABLE user_identities (
    provider  text NOT NULL CHECK (provider IN ('github','google')),
    subject   text NOT NULL,                              -- the provider's stable id, never the email
    user_id   uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    linked_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, subject)
);

CREATE TABLE user_roles (
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role    text NOT NULL CHECK (role IN ('CANDIDATE','AUTHOR','REVIEWER','ORG_ADMIN','ADMIN')),
    PRIMARY KEY (user_id, role)
);
