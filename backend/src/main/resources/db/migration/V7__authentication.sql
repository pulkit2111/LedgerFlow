CREATE TABLE auth_sessions (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES accounts(id),
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz
);
CREATE INDEX auth_session_expiry ON auth_sessions(expires_at);
CREATE TABLE refresh_tokens (
    digest bytea PRIMARY KEY,
    session_id uuid NOT NULL REFERENCES auth_sessions(id) ON DELETE CASCADE,
    used_at timestamptz
);
CREATE INDEX refresh_session ON refresh_tokens(session_id);
CREATE TABLE auth_windows (
    bucket bytea PRIMARY KEY,
    expires_at timestamptz NOT NULL,
    attempts integer NOT NULL
);
CREATE TABLE auth_events (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    owner_id uuid,
    event text NOT NULL
);
CREATE INDEX auth_event_time ON auth_events(occurred_at);
