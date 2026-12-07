CREATE TABLE app.subscription (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES app.user_account(id) ON DELETE CASCADE,
    status VARCHAR(16) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    period_start_at TIMESTAMPTZ NOT NULL,
    period_end_at TIMESTAMPTZ NOT NULL,
    cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_subscription_status CHECK (status IN ('ACTIVE', 'CANCELED', 'EXPIRED')),
    CONSTRAINT ck_subscription_provider CHECK (provider IN ('simulated')),
    CONSTRAINT ck_subscription_period CHECK (period_end_at > period_start_at)
);

CREATE INDEX ix_subscription_account_created
    ON app.subscription (account_id, created_at DESC);

CREATE INDEX ix_subscription_due
    ON app.subscription (period_end_at)
    WHERE status IN ('ACTIVE', 'CANCELED');

ALTER TABLE app.habit
    ADD COLUMN hidden_at TIMESTAMPTZ,
    ADD COLUMN hidden_reason VARCHAR(32),
    ADD COLUMN removal_scheduled_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_habit_hidden_reason CHECK (
        (hidden_at IS NULL AND hidden_reason IS NULL)
        OR (hidden_at IS NOT NULL AND hidden_reason = 'PLAN_DOWNGRADE')
    );

CREATE INDEX ix_habit_due_removal
    ON app.habit (removal_scheduled_at)
    WHERE hidden_at IS NOT NULL;
