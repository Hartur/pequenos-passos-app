import { randomUUID } from "node:crypto";
import { expect } from "vitest";
import * as habits from "@/app/api/v1/habits/route";
import * as habit from "@/app/api/v1/habits/[habitId]/route";
import * as archive from "@/app/api/v1/habits/[habitId]/archive/route";
import * as unarchive from "@/app/api/v1/habits/[habitId]/unarchive/route";
import * as logs from "@/app/api/v1/habits/[habitId]/logs/route";
import * as log from "@/app/api/v1/habits/[habitId]/logs/[logId]/route";
import { accessTokenKey, issueAccessToken } from "@/server/auth/access-token";
import { localDateAt, parseZoneId, type ZoneId } from "@/domain/time/zone-id";
import { plusDays, type LocalDate } from "@/domain/time/local-date";
import { TEST_JWT_SECRET, call, insertConfirmedAccount } from "../support/api";
import type { TestDatabase } from "../support/database";

export { habits, habit, archive, unarchive, logs, log };

export interface TestAccount {
  id: string;
  token: string;
}

/** A confirmed account with the given plan and time zone, and an access token for it. */
export async function createAccount(
  database: TestDatabase,
  options: { plan?: "FREE" | "PREMIUM"; timezone?: string } = {},
): Promise<TestAccount> {
  const id = await insertConfirmedAccount(database, `${randomUUID()}@example.com`);
  await database.client`
    UPDATE app.user_account SET plan = ${options.plan ?? "FREE"}, timezone = ${options.timezone ?? "UTC"} WHERE id = ${id}`;
  const { value } = await issueAccessToken(accessTokenKey(TEST_JWT_SECRET), id);
  return { id, token: value };
}

export async function setChoicePending(database: TestDatabase, accountId: string): Promise<void> {
  await database.client`UPDATE app.user_account SET active_habit_choice_pending = true WHERE id = ${accountId}`;
}

export function today(timezone = "UTC"): LocalDate {
  return localDateAt(new Date(), parseZoneId(timezone) as ZoneId);
}

export function daysFromToday(days: number, timezone = "UTC"): LocalDate {
  return plusDays(today(timezone), days);
}

export function createHabitRequest(account: TestAccount, body: Record<string, unknown>) {
  return call(habits.POST, "POST", "/api/v1/habits", { token: account.token, body });
}

/** Creates a habit through the API and returns its id. */
export async function createHabit(account: TestAccount, name = "Leitura", extra: Record<string, unknown> = {}) {
  const id = randomUUID();
  const response = await createHabitRequest(account, { id, name, ...extra });
  expect(response.status).toBe(201);
  return id;
}

export function habitCall(
  handler: (typeof habit)["GET"],
  method: string,
  account: TestAccount,
  habitId: string,
  suffix = "",
  body?: unknown,
) {
  return call(handler, method, `/api/v1/habits/${habitId}${suffix}`, { token: account.token, params: { habitId }, body });
}

export function putLog(account: TestAccount, habitId: string, logId: string, body: Record<string, unknown>) {
  return call(log.PUT, "PUT", `/api/v1/habits/${habitId}/logs/${logId}`, {
    token: account.token,
    params: { habitId, logId },
    body,
  });
}

export function deleteLog(account: TestAccount, habitId: string, logId: string) {
  return call(log.DELETE, "DELETE", `/api/v1/habits/${habitId}/logs/${logId}`, {
    token: account.token,
    params: { habitId, logId },
  });
}

export function listLogs(account: TestAccount, habitId: string, from: string, to: string) {
  return call(logs.GET, "GET", `/api/v1/habits/${habitId}/logs?from=${from}&to=${to}`, {
    token: account.token,
    params: { habitId },
  });
}

/** Creates a log through the API and checks it was created. */
export async function createLog(
  account: TestAccount,
  habitId: string,
  date: string,
  status = "DONE",
  extra: Record<string, unknown> = {},
): Promise<string> {
  const id = randomUUID();
  const response = await putLog(account, habitId, id, { date, status, ...extra });
  expect(response.status).toBe(201);
  return id;
}

export async function accountSeq(database: TestDatabase, accountId: string): Promise<number> {
  const [row] = await database.client<{ change_seq: string }[]>`
    SELECT change_seq FROM app.user_account WHERE id = ${accountId}`;
  return Number(row.change_seq);
}

export async function tombstone(database: TestDatabase, accountId: string, type: string, id: string) {
  const [row] = await database.client<{ reason: string; version: string; change_seq: string }[]>`
    SELECT reason, version, change_seq FROM app.sync_tombstone
    WHERE account_id = ${accountId} AND entity_type = ${type} AND entity_id = ${id}`;
  return row === undefined ? undefined : { reason: row.reason, version: Number(row.version), changeSeq: Number(row.change_seq) };
}
