-- SHA-256 hashes of rotated refresh tokens, so reusing an old token revokes the whole chain (design 06 §3.2).
CREATE TABLE oauth2_refresh_token_history (
    token_hash       text PRIMARY KEY,
    authorization_id varchar(100) NOT NULL,
    principal_name   varchar(200) NOT NULL,
    rotated_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX oauth2_refresh_token_history_auth ON oauth2_refresh_token_history (authorization_id);
