-- Accounts created before this migration never accepted the terms, so both columns stay null for them.
ALTER TABLE app.user_account
    ADD COLUMN terms_version VARCHAR(32),
    ADD COLUMN terms_accepted_at TIMESTAMPTZ;
