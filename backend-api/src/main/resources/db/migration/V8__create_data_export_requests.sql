CREATE TABLE app.data_export_request (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES app.user_account(id) ON DELETE CASCADE,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    file_bytes BYTEA,
    CONSTRAINT ck_data_export_status CHECK (status IN ('PENDING', 'READY', 'FAILED')),
    CONSTRAINT ck_data_export_file_state CHECK (
        (status = 'READY' AND file_bytes IS NOT NULL)
        OR (status IN ('PENDING', 'FAILED') AND file_bytes IS NULL)
    )
);

CREATE INDEX ix_data_export_account_created
    ON app.data_export_request (account_id, created_at DESC);

CREATE INDEX ix_data_export_expiry
    ON app.data_export_request (expires_at);
