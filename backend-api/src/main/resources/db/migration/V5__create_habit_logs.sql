ALTER TABLE app.habit
    ADD CONSTRAINT uq_habit_id_account UNIQUE (id, account_id);

CREATE TABLE app.habit_log (
    id UUID PRIMARY KEY,
    habit_id UUID NOT NULL,
    account_id UUID NOT NULL,
    record_date DATE NOT NULL,
    status VARCHAR(24) NOT NULL,
    quantity NUMERIC(12, 3),
    duration_minutes INTEGER,
    observation VARCHAR(1000),
    source VARCHAR(16) NOT NULL,
    declared_at TIMESTAMPTZ NOT NULL,
    occurred_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_habit_log_owner_habit FOREIGN KEY (habit_id, account_id)
        REFERENCES app.habit (id, account_id) ON DELETE CASCADE,
    CONSTRAINT ck_habit_log_status CHECK (status IN ('DONE', 'PARTIALLY_DONE', 'NOT_DONE')),
    CONSTRAINT ck_habit_log_source CHECK (source IN ('WEB', 'ANDROID')),
    CONSTRAINT ck_habit_log_quantity CHECK (quantity IS NULL OR quantity >= 0),
    CONSTRAINT ck_habit_log_duration CHECK (duration_minutes IS NULL OR duration_minutes BETWEEN 0 AND 1440)
);

CREATE INDEX ix_habit_log_account_habit_date
    ON app.habit_log (account_id, habit_id, record_date, created_at);

CREATE INDEX ix_habit_log_account_date
    ON app.habit_log (account_id, record_date);
