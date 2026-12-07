CREATE TABLE app.habit_goal_history (
    id UUID PRIMARY KEY,
    habit_id UUID NOT NULL,
    account_id UUID NOT NULL,
    goal NUMERIC(12, 3) NOT NULL,
    unit VARCHAR(40),
    valid_from TIMESTAMPTZ NOT NULL,
    valid_until TIMESTAMPTZ,
    CONSTRAINT fk_habit_goal_history_habit FOREIGN KEY (habit_id, account_id)
        REFERENCES app.habit (id, account_id) ON DELETE CASCADE,
    CONSTRAINT ck_habit_goal_history_period CHECK (valid_until IS NULL OR valid_until > valid_from)
);

CREATE INDEX ix_habit_goal_history_habit_period
    ON app.habit_goal_history (account_id, habit_id, valid_from);
