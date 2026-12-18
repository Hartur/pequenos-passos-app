ALTER TABLE app.user_account
    ADD COLUMN change_seq BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN sync_purged_through_seq BIGINT NOT NULL DEFAULT 0;

ALTER TABLE app.habit
    ADD COLUMN version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN change_seq BIGINT NOT NULL DEFAULT 0;

ALTER TABLE app.habit_log
    ADD COLUMN version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN change_seq BIGINT NOT NULL DEFAULT 0;

-- Existing rows receive per-account numbers 1..n (habits and logs share the counter), ordered by last update.
WITH numbered AS (
    SELECT entity_type, id,
           row_number() OVER (PARTITION BY account_id ORDER BY updated_at, entity_type, id) AS seq
    FROM (
        SELECT 'HABIT' AS entity_type, id, account_id, updated_at FROM app.habit
        UNION ALL
        SELECT 'HABIT_LOG', id, account_id, updated_at FROM app.habit_log
    ) AS entities
)
UPDATE app.habit SET change_seq = numbered.seq
FROM numbered WHERE numbered.entity_type = 'HABIT' AND numbered.id = habit.id;

WITH numbered AS (
    SELECT entity_type, id,
           row_number() OVER (PARTITION BY account_id ORDER BY updated_at, entity_type, id) AS seq
    FROM (
        SELECT 'HABIT' AS entity_type, id, account_id, updated_at FROM app.habit
        UNION ALL
        SELECT 'HABIT_LOG', id, account_id, updated_at FROM app.habit_log
    ) AS entities
)
UPDATE app.habit_log SET change_seq = numbered.seq
FROM numbered WHERE numbered.entity_type = 'HABIT_LOG' AND numbered.id = habit_log.id;

UPDATE app.user_account account
SET change_seq = counts.total
FROM (
    SELECT account_id, count(*) AS total
    FROM (
        SELECT account_id FROM app.habit
        UNION ALL
        SELECT account_id FROM app.habit_log
    ) AS entities
    GROUP BY account_id
) AS counts
WHERE counts.account_id = account.id;

ALTER TABLE app.habit ALTER COLUMN change_seq DROP DEFAULT;
ALTER TABLE app.habit_log ALTER COLUMN change_seq DROP DEFAULT;

CREATE INDEX ix_habit_account_change_seq ON app.habit (account_id, change_seq);
CREATE INDEX ix_habit_log_account_change_seq ON app.habit_log (account_id, change_seq);

CREATE TABLE app.sync_tombstone (
    account_id UUID NOT NULL REFERENCES app.user_account(id) ON DELETE CASCADE,
    entity_type VARCHAR(16) NOT NULL,
    entity_id UUID NOT NULL,
    reason VARCHAR(16) NOT NULL,
    version BIGINT NOT NULL,
    change_seq BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_sync_tombstone PRIMARY KEY (account_id, entity_type, entity_id),
    CONSTRAINT ck_sync_tombstone_entity_type CHECK (entity_type IN ('HABIT', 'HABIT_LOG')),
    CONSTRAINT ck_sync_tombstone_reason CHECK (reason IN ('DELETED', 'HIDDEN'))
);

CREATE INDEX ix_sync_tombstone_account_change_seq ON app.sync_tombstone (account_id, change_seq);
CREATE INDEX ix_sync_tombstone_created_at ON app.sync_tombstone (created_at);

-- Habits already hidden by a plan downgrade are announced to devices as HIDDEN tombstones.
INSERT INTO app.sync_tombstone (account_id, entity_type, entity_id, reason, version, change_seq, created_at)
SELECT account_id, 'HABIT', id, 'HIDDEN', version, change_seq, hidden_at
FROM app.habit WHERE hidden_at IS NOT NULL;

ALTER TABLE app.habit_log DROP CONSTRAINT ck_habit_log_source;
ALTER TABLE app.habit_log
    ADD CONSTRAINT ck_habit_log_source CHECK (source IN ('WEB', 'ANDROID', 'NOTIFICATION'));
