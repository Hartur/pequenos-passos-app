-- Email confirmation and password reset now use 5-digit codes looked up by account, not by hash.
-- Codes of different accounts may coincide, so the hash is no longer unique; each code allows 5 wrong attempts.
ALTER TABLE app.password_reset_token ADD COLUMN failed_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE app.password_reset_token DROP CONSTRAINT uq_password_reset_token_hash;
UPDATE app.password_reset_token SET used_at = CURRENT_TIMESTAMP WHERE used_at IS NULL;

ALTER TABLE app.email_confirmation_token ADD COLUMN failed_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE app.email_confirmation_token DROP CONSTRAINT uq_email_confirmation_token_hash;
UPDATE app.email_confirmation_token SET used_at = CURRENT_TIMESTAMP WHERE used_at IS NULL;
