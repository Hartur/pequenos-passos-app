CREATE TABLE app.password_reset_token (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES app.user_account(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_password_reset_token_hash UNIQUE (token_hash)
);

CREATE INDEX ix_password_reset_token_account_created
    ON app.password_reset_token (account_id, created_at DESC);
