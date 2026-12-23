import { expect } from "vitest";
import * as subscription from "@/app/api/v1/me/subscription/route";
import * as cancel from "@/app/api/v1/me/subscription/cancel/route";
import * as resume from "@/app/api/v1/me/subscription/resume/route";
import * as activeHabit from "@/app/api/v1/me/active-habit/route";
import { dbTimestampToMicros, type EpochMicros } from "@/server/time/micro-instant";
import { call } from "../support/api";
import type { TestDatabase } from "../support/database";
import type { TestAccount } from "../habits/support";

export { subscription, cancel, resume, activeHabit };

export const SECOND = BigInt(1_000_000);
export const DAY = BigInt(86_400) * SECOND;

export function getSubscription(account: TestAccount) {
  return call(subscription.GET, "GET", "/api/v1/me/subscription", { token: account.token });
}

export function postSubscribe(account: TestAccount) {
  return call(subscription.POST, "POST", "/api/v1/me/subscription", { token: account.token, body: {} });
}

export function postCancel(account: TestAccount) {
  return call(cancel.POST, "POST", "/api/v1/me/subscription/cancel", { token: account.token, body: {} });
}

export function postResume(account: TestAccount) {
  return call(resume.POST, "POST", "/api/v1/me/subscription/resume", { token: account.token, body: {} });
}

export function getChoice(account: TestAccount) {
  return call(activeHabit.GET, "GET", "/api/v1/me/active-habit", { token: account.token });
}

export function postChoice(account: TestAccount, body: unknown) {
  return call(activeHabit.POST, "POST", "/api/v1/me/active-habit", { token: account.token, body });
}

/** Subscribes through the API and returns the subscription id. */
export async function subscribe(account: TestAccount): Promise<string> {
  const response = await postSubscribe(account);
  expect(response.status).toBe(200);
  return (await response.json()).id;
}

export interface SubscriptionRow {
  status: string;
  periodStartAt: EpochMicros;
  periodEndAt: EpochMicros;
  cancelAtPeriodEnd: boolean;
}

export async function subscriptionRow(database: TestDatabase, id: string): Promise<SubscriptionRow> {
  const [row] = await database.client<
    { status: string; period_start_at: string; period_end_at: string; cancel_at_period_end: boolean }[]
  >`SELECT status, period_start_at::text, period_end_at::text, cancel_at_period_end FROM app.subscription WHERE id = ${id}`;
  return {
    status: row.status,
    periodStartAt: dbTimestampToMicros(row.period_start_at),
    periodEndAt: dbTimestampToMicros(row.period_end_at),
    cancelAtPeriodEnd: row.cancel_at_period_end,
  };
}

export async function accountRow(database: TestDatabase, accountId: string) {
  const [row] = await database.client<{ plan: string; active_habit_choice_pending: boolean }[]>`
    SELECT plan, active_habit_choice_pending FROM app.user_account WHERE id = ${accountId}`;
  return { plan: row.plan, pending: row.active_habit_choice_pending };
}

export async function habitRow(database: TestDatabase, habitId: string) {
  const [row] = await database.client<
    {
      hidden_at: string | null;
      hidden_reason: string | null;
      archived_at: string | null;
      removal_scheduled_at: string | null;
      version: string;
      change_seq: string;
    }[]
  >`SELECT hidden_at::text, hidden_reason, archived_at::text, removal_scheduled_at::text, version, change_seq
    FROM app.habit WHERE id = ${habitId}`;
  if (row === undefined) {
    return undefined;
  }
  return {
    hiddenAt: row.hidden_at,
    hiddenReason: row.hidden_reason,
    archivedAt: row.archived_at,
    removalScheduledAt: row.removal_scheduled_at === null ? null : dbTimestampToMicros(row.removal_scheduled_at),
    version: Number(row.version),
    changeSeq: Number(row.change_seq),
  };
}

export async function logRow(database: TestDatabase, logId: string) {
  const [row] = await database.client<{ version: string; change_seq: string }[]>`
    SELECT version, change_seq FROM app.habit_log WHERE id = ${logId}`;
  return row === undefined ? undefined : { version: Number(row.version), changeSeq: Number(row.change_seq) };
}

export async function rowCount(database: TestDatabase, table: "habit" | "habit_log" | "habit_goal_history" | "subscription", accountId: string) {
  // The table name comes from the closed list of the parameter type.
  const [row] = await database.client<{ total: string }[]>`
    SELECT count(*) AS total FROM ${database.client(`app.${table}`)} WHERE account_id = ${accountId}`;
  return Number(row.total);
}

export async function goalHistoryCount(database: TestDatabase, habitId: string) {
  const [row] = await database.client<{ total: string }[]>`
    SELECT count(*) AS total FROM app.habit_goal_history WHERE habit_id = ${habitId}`;
  return Number(row.total);
}
