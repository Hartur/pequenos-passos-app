ALTER TABLE app.user_account
    ADD COLUMN active_habit_choice_pending BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE app.habit (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES app.user_account(id) ON DELETE CASCADE,
    name VARCHAR(80) NOT NULL,
    description VARCHAR(500),
    category VARCHAR(40),
    unit VARCHAR(40),
    goal NUMERIC(12, 3),
    frequency VARCHAR(16),
    days_of_week_mask SMALLINT NOT NULL DEFAULT 127,
    context VARCHAR(500),
    preferred_time TIME,
    start_date DATE NOT NULL,
    archived_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_habit_name_not_blank CHECK (length(trim(name)) > 0),
    CONSTRAINT ck_habit_goal_positive CHECK (goal IS NULL OR goal > 0),
    CONSTRAINT ck_habit_frequency CHECK (frequency IS NULL OR frequency IN ('DAILY', 'SELECTED_DAYS')),
    CONSTRAINT ck_habit_days_of_week_mask CHECK (days_of_week_mask BETWEEN 0 AND 127)
);

CREATE INDEX ix_habit_account_archived_created
    ON app.habit (account_id, archived_at, created_at);
