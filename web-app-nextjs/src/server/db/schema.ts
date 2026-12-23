// Gerado por `npm run db:pull` a partir das migrações Flyway de backend-api/. Não edite à mão.
import { pgTable, pgSchema, unique, check, uuid, varchar, boolean, timestamp, bigint, index, foreignKey, numeric, integer, smallint, time, date, primaryKey } from "drizzle-orm/pg-core"
import { sql } from "drizzle-orm"
import { bytea } from "./custom-types"

export const app = pgSchema("app");


export const userAccountInApp = app.table("user_account", {
	id: uuid().primaryKey().notNull(),
	email: varchar({ length: 254 }).notNull(),
	passwordHash: varchar("password_hash", { length: 100 }).notNull(),
	displayName: varchar("display_name", { length: 80 }),
	timezone: varchar({ length: 64 }).default('UTC').notNull(),
	emailConfirmed: boolean("email_confirmed").default(false).notNull(),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
	updatedAt: timestamp("updated_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
	plan: varchar({ length: 16 }).default('FREE').notNull(),
	activeHabitChoicePending: boolean("active_habit_choice_pending").default(false).notNull(),
	// You can use { mode: "bigint" } if numbers are exceeding js number limitations
	changeSeq: bigint("change_seq", { mode: "number" }).default(0).notNull(),
	// You can use { mode: "bigint" } if numbers are exceeding js number limitations
	syncPurgedThroughSeq: bigint("sync_purged_through_seq", { mode: "number" }).default(0).notNull(),
	termsVersion: varchar("terms_version", { length: 32 }),
	termsAcceptedAt: timestamp("terms_accepted_at", { withTimezone: true, mode: 'string' }),
}, (table) => [
	unique("uq_user_account_email").on(table.email),
	check("ck_user_account_plan", sql`(plan)::text = ANY ((ARRAY['FREE'::character varying, 'PREMIUM'::character varying])::text[])`),
]);

export const refreshTokenInApp = app.table("refresh_token", {
	id: uuid().primaryKey().notNull(),
	accountId: uuid("account_id").notNull(),
	tokenHash: varchar("token_hash", { length: 64 }).notNull(),
	expiresAt: timestamp("expires_at", { withTimezone: true, mode: 'string' }).notNull(),
	revokedAt: timestamp("revoked_at", { withTimezone: true, mode: 'string' }),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
}, (table) => [
	index("ix_refresh_token_account_active").using("btree", table.accountId.asc().nullsLast().op("timestamptz_ops"), table.expiresAt.asc().nullsLast().op("timestamptz_ops")).where(sql`(revoked_at IS NULL)`),
	foreignKey({
			columns: [table.accountId],
			foreignColumns: [userAccountInApp.id],
			name: "refresh_token_account_id_fkey"
		}).onDelete("cascade"),
	unique("uq_refresh_token_hash").on(table.tokenHash),
]);

export const subscriptionInApp = app.table("subscription", {
	id: uuid().primaryKey().notNull(),
	accountId: uuid("account_id").notNull(),
	status: varchar({ length: 16 }).notNull(),
	provider: varchar({ length: 32 }).notNull(),
	periodStartAt: timestamp("period_start_at", { withTimezone: true, mode: 'string' }).notNull(),
	periodEndAt: timestamp("period_end_at", { withTimezone: true, mode: 'string' }).notNull(),
	cancelAtPeriodEnd: boolean("cancel_at_period_end").default(false).notNull(),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
	updatedAt: timestamp("updated_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
}, (table) => [
	index("ix_subscription_account_created").using("btree", table.accountId.asc().nullsLast().op("timestamptz_ops"), table.createdAt.desc().nullsFirst().op("timestamptz_ops")),
	index("ix_subscription_due").using("btree", table.periodEndAt.asc().nullsLast().op("timestamptz_ops")).where(sql`((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'CANCELED'::character varying])::text[]))`),
	foreignKey({
			columns: [table.accountId],
			foreignColumns: [userAccountInApp.id],
			name: "subscription_account_id_fkey"
		}).onDelete("cascade"),
	check("ck_subscription_status", sql`(status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'CANCELED'::character varying, 'EXPIRED'::character varying])::text[])`),
	check("ck_subscription_provider", sql`(provider)::text = 'simulated'::text`),
	check("ck_subscription_period", sql`period_end_at > period_start_at`),
]);

export const habitGoalHistoryInApp = app.table("habit_goal_history", {
	id: uuid().primaryKey().notNull(),
	habitId: uuid("habit_id").notNull(),
	accountId: uuid("account_id").notNull(),
	goal: numeric({ precision: 12, scale:  3 }).notNull(),
	unit: varchar({ length: 40 }),
	validFrom: timestamp("valid_from", { withTimezone: true, mode: 'string' }).notNull(),
	validUntil: timestamp("valid_until", { withTimezone: true, mode: 'string' }),
}, (table) => [
	index("ix_habit_goal_history_habit_period").using("btree", table.accountId.asc().nullsLast().op("timestamptz_ops"), table.habitId.asc().nullsLast().op("timestamptz_ops"), table.validFrom.asc().nullsLast().op("timestamptz_ops")),
	foreignKey({
			columns: [table.habitId, table.accountId],
			foreignColumns: [habitInApp.id, habitInApp.accountId],
			name: "fk_habit_goal_history_habit"
		}).onDelete("cascade"),
	check("ck_habit_goal_history_period", sql`(valid_until IS NULL) OR (valid_until > valid_from)`),
]);

export const dataExportRequestInApp = app.table("data_export_request", {
	id: uuid().primaryKey().notNull(),
	accountId: uuid("account_id").notNull(),
	status: varchar({ length: 16 }).notNull(),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
	expiresAt: timestamp("expires_at", { withTimezone: true, mode: 'string' }).notNull(),
	fileBytes: bytea("file_bytes"),
}, (table) => [
	index("ix_data_export_account_created").using("btree", table.accountId.asc().nullsLast().op("timestamptz_ops"), table.createdAt.desc().nullsFirst().op("timestamptz_ops")),
	index("ix_data_export_expiry").using("btree", table.expiresAt.asc().nullsLast().op("timestamptz_ops")),
	foreignKey({
			columns: [table.accountId],
			foreignColumns: [userAccountInApp.id],
			name: "data_export_request_account_id_fkey"
		}).onDelete("cascade"),
	check("ck_data_export_status", sql`(status)::text = ANY ((ARRAY['PENDING'::character varying, 'READY'::character varying, 'FAILED'::character varying])::text[])`),
	check("ck_data_export_file_state", sql`(((status)::text = 'READY'::text) AND (file_bytes IS NOT NULL)) OR (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'FAILED'::character varying])::text[])) AND (file_bytes IS NULL))`),
]);

export const passwordResetTokenInApp = app.table("password_reset_token", {
	id: uuid().primaryKey().notNull(),
	accountId: uuid("account_id").notNull(),
	tokenHash: varchar("token_hash", { length: 64 }).notNull(),
	expiresAt: timestamp("expires_at", { withTimezone: true, mode: 'string' }).notNull(),
	usedAt: timestamp("used_at", { withTimezone: true, mode: 'string' }),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
	failedAttempts: integer("failed_attempts").default(0).notNull(),
}, (table) => [
	index("ix_password_reset_token_account_created").using("btree", table.accountId.asc().nullsLast().op("timestamptz_ops"), table.createdAt.desc().nullsFirst().op("timestamptz_ops")),
	foreignKey({
			columns: [table.accountId],
			foreignColumns: [userAccountInApp.id],
			name: "password_reset_token_account_id_fkey"
		}).onDelete("cascade"),
]);

export const emailConfirmationTokenInApp = app.table("email_confirmation_token", {
	id: uuid().primaryKey().notNull(),
	accountId: uuid("account_id").notNull(),
	tokenHash: varchar("token_hash", { length: 64 }).notNull(),
	expiresAt: timestamp("expires_at", { withTimezone: true, mode: 'string' }).notNull(),
	usedAt: timestamp("used_at", { withTimezone: true, mode: 'string' }),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
	failedAttempts: integer("failed_attempts").default(0).notNull(),
}, (table) => [
	index("ix_email_confirmation_token_account_created").using("btree", table.accountId.asc().nullsLast().op("timestamptz_ops"), table.createdAt.desc().nullsFirst().op("timestamptz_ops")),
	foreignKey({
			columns: [table.accountId],
			foreignColumns: [userAccountInApp.id],
			name: "email_confirmation_token_account_id_fkey"
		}).onDelete("cascade"),
]);

export const habitInApp = app.table("habit", {
	id: uuid().primaryKey().notNull(),
	accountId: uuid("account_id").notNull(),
	name: varchar({ length: 80 }).notNull(),
	description: varchar({ length: 500 }),
	category: varchar({ length: 40 }),
	unit: varchar({ length: 40 }),
	goal: numeric({ precision: 12, scale:  3 }),
	frequency: varchar({ length: 16 }),
	daysOfWeekMask: smallint("days_of_week_mask").default(127).notNull(),
	context: varchar({ length: 500 }),
	preferredTime: time("preferred_time"),
	startDate: date("start_date").notNull(),
	archivedAt: timestamp("archived_at", { withTimezone: true, mode: 'string' }),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
	updatedAt: timestamp("updated_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
	hiddenAt: timestamp("hidden_at", { withTimezone: true, mode: 'string' }),
	hiddenReason: varchar("hidden_reason", { length: 32 }),
	removalScheduledAt: timestamp("removal_scheduled_at", { withTimezone: true, mode: 'string' }),
	// You can use { mode: "bigint" } if numbers are exceeding js number limitations
	version: bigint({ mode: "number" }).default(1).notNull(),
	// You can use { mode: "bigint" } if numbers are exceeding js number limitations
	changeSeq: bigint("change_seq", { mode: "number" }).notNull(),
}, (table) => [
	index("ix_habit_account_archived_created").using("btree", table.accountId.asc().nullsLast().op("timestamptz_ops"), table.archivedAt.asc().nullsLast().op("timestamptz_ops"), table.createdAt.asc().nullsLast().op("timestamptz_ops")),
	index("ix_habit_account_change_seq").using("btree", table.accountId.asc().nullsLast().op("uuid_ops"), table.changeSeq.asc().nullsLast().op("uuid_ops")),
	index("ix_habit_due_removal").using("btree", table.removalScheduledAt.asc().nullsLast().op("timestamptz_ops")).where(sql`(hidden_at IS NOT NULL)`),
	foreignKey({
			columns: [table.accountId],
			foreignColumns: [userAccountInApp.id],
			name: "habit_account_id_fkey"
		}).onDelete("cascade"),
	unique("uq_habit_id_account").on(table.id, table.accountId),
	check("ck_habit_name_not_blank", sql`length(TRIM(BOTH FROM name)) > 0`),
	check("ck_habit_goal_positive", sql`(goal IS NULL) OR (goal > (0)::numeric)`),
	check("ck_habit_frequency", sql`(frequency IS NULL) OR ((frequency)::text = ANY ((ARRAY['DAILY'::character varying, 'SELECTED_DAYS'::character varying])::text[]))`),
	check("ck_habit_days_of_week_mask", sql`(days_of_week_mask >= 0) AND (days_of_week_mask <= 127)`),
	check("ck_habit_hidden_reason", sql`((hidden_at IS NULL) AND (hidden_reason IS NULL)) OR ((hidden_at IS NOT NULL) AND ((hidden_reason)::text = 'PLAN_DOWNGRADE'::text))`),
]);

export const habitLogInApp = app.table("habit_log", {
	id: uuid().primaryKey().notNull(),
	habitId: uuid("habit_id").notNull(),
	accountId: uuid("account_id").notNull(),
	recordDate: date("record_date").notNull(),
	status: varchar({ length: 24 }).notNull(),
	quantity: numeric({ precision: 12, scale:  3 }),
	durationMinutes: integer("duration_minutes"),
	observation: varchar({ length: 1000 }),
	source: varchar({ length: 16 }).notNull(),
	declaredAt: timestamp("declared_at", { withTimezone: true, mode: 'string' }).notNull(),
	occurredAt: timestamp("occurred_at", { withTimezone: true, mode: 'string' }),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).notNull(),
	updatedAt: timestamp("updated_at", { withTimezone: true, mode: 'string' }).notNull(),
	// You can use { mode: "bigint" } if numbers are exceeding js number limitations
	version: bigint({ mode: "number" }).default(1).notNull(),
	// You can use { mode: "bigint" } if numbers are exceeding js number limitations
	changeSeq: bigint("change_seq", { mode: "number" }).notNull(),
}, (table) => [
	index("ix_habit_log_account_change_seq").using("btree", table.accountId.asc().nullsLast().op("int8_ops"), table.changeSeq.asc().nullsLast().op("uuid_ops")),
	index("ix_habit_log_account_date").using("btree", table.accountId.asc().nullsLast().op("date_ops"), table.recordDate.asc().nullsLast().op("uuid_ops")),
	index("ix_habit_log_account_habit_date").using("btree", table.accountId.asc().nullsLast().op("timestamptz_ops"), table.habitId.asc().nullsLast().op("date_ops"), table.recordDate.asc().nullsLast().op("uuid_ops"), table.createdAt.asc().nullsLast().op("timestamptz_ops")),
	foreignKey({
			columns: [table.habitId, table.accountId],
			foreignColumns: [habitInApp.id, habitInApp.accountId],
			name: "fk_habit_log_owner_habit"
		}).onDelete("cascade"),
	check("ck_habit_log_status", sql`(status)::text = ANY ((ARRAY['DONE'::character varying, 'PARTIALLY_DONE'::character varying, 'NOT_DONE'::character varying])::text[])`),
	check("ck_habit_log_quantity", sql`(quantity IS NULL) OR (quantity >= (0)::numeric)`),
	check("ck_habit_log_duration", sql`(duration_minutes IS NULL) OR ((duration_minutes >= 0) AND (duration_minutes <= 1440))`),
	check("ck_habit_log_source", sql`(source)::text = ANY ((ARRAY['WEB'::character varying, 'ANDROID'::character varying, 'NOTIFICATION'::character varying])::text[])`),
]);

export const syncTombstoneInApp = app.table("sync_tombstone", {
	accountId: uuid("account_id").notNull(),
	entityType: varchar("entity_type", { length: 16 }).notNull(),
	entityId: uuid("entity_id").notNull(),
	reason: varchar({ length: 16 }).notNull(),
	// You can use { mode: "bigint" } if numbers are exceeding js number limitations
	version: bigint({ mode: "number" }).notNull(),
	// You can use { mode: "bigint" } if numbers are exceeding js number limitations
	changeSeq: bigint("change_seq", { mode: "number" }).notNull(),
	createdAt: timestamp("created_at", { withTimezone: true, mode: 'string' }).default(sql`CURRENT_TIMESTAMP`).notNull(),
}, (table) => [
	index("ix_sync_tombstone_account_change_seq").using("btree", table.accountId.asc().nullsLast().op("uuid_ops"), table.changeSeq.asc().nullsLast().op("uuid_ops")),
	index("ix_sync_tombstone_created_at").using("btree", table.createdAt.asc().nullsLast().op("timestamptz_ops")),
	foreignKey({
			columns: [table.accountId],
			foreignColumns: [userAccountInApp.id],
			name: "sync_tombstone_account_id_fkey"
		}).onDelete("cascade"),
	primaryKey({ columns: [table.entityType, table.entityId, table.accountId], name: "pk_sync_tombstone"}),
	check("ck_sync_tombstone_entity_type", sql`(entity_type)::text = ANY ((ARRAY['HABIT'::character varying, 'HABIT_LOG'::character varying])::text[])`),
	check("ck_sync_tombstone_reason", sql`(reason)::text = ANY ((ARRAY['DELETED'::character varying, 'HIDDEN'::character varying])::text[])`),
]);
