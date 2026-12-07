ALTER TABLE app.user_account
    ADD COLUMN plan VARCHAR(16) NOT NULL DEFAULT 'FREE';

ALTER TABLE app.user_account
    ADD CONSTRAINT ck_user_account_plan CHECK (plan IN ('FREE', 'PREMIUM'));
