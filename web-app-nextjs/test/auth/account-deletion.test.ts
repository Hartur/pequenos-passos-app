import { randomUUID } from "node:crypto";
import { describe, expect, it, vi } from "vitest";
import * as login from "@/app/api/v1/auth/login/route";
import * as emailConfirmations from "@/app/api/v1/auth/email-confirmations/route";
import * as passwordResets from "@/app/api/v1/auth/password-resets/route";
import * as me from "@/app/api/v1/me/route";
import { PASSWORD, call, insertConfirmedAccount, setupApiTestDatabase } from "../support/api";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();

/** Every table holding account data, keyed by the column that points to the account. */
const ACCOUNT_TABLES: Record<string, string> = {
  "app.user_account": "id",
  "app.refresh_token": "account_id",
  "app.habit": "account_id",
  "app.habit_log": "account_id",
  "app.habit_goal_history": "account_id",
  "app.sync_tombstone": "account_id",
  "app.subscription": "account_id",
  "app.data_export_request": "account_id",
  "app.password_reset_token": "account_id",
  "app.email_confirmation_token": "account_id",
};

type Counts = Record<string, number>;

async function countsFor(accountId: string): Promise<Counts> {
  const counts: Counts = {};
  for (const [table, column] of Object.entries(ACCOUNT_TABLES)) {
    // Table and column names come from the fixed list above; the id is a parameter.
    const [row] = await harness.database.client.unsafe<{ count: string }[]>(
      `SELECT count(*) AS count FROM ${table} WHERE ${column} = $1`,
      [accountId],
    );
    counts[table] = Number(row.count);
  }
  return counts;
}

async function totalCounts(): Promise<Counts> {
  const counts: Counts = {};
  for (const table of Object.keys(ACCOUNT_TABLES)) {
    const [row] = await harness.database.client.unsafe<{ count: string }[]>(`SELECT count(*) AS count FROM ${table}`);
    counts[table] = Number(row.count);
  }
  return counts;
}

/**
 * Creates an account with rows in every account table, through the API where
 * this phase has endpoints and directly in the database otherwise, and returns
 * its access token.
 */
async function populateAccount(email: string): Promise<{ id: string; accessToken: string }> {
  const sql = harness.database.client;
  const id = await insertConfirmedAccount(harness.database, email);
  const { accessToken } = await (
    await call(login.POST, "POST", "/api/v1/auth/login", { body: { email, password: PASSWORD, clientType: "ANDROID" } })
  ).json();
  await call(passwordResets.POST, "POST", "/api/v1/auth/password-resets", { body: { email } });
  // The resend endpoint only serves unconfirmed accounts: unconfirm, send, confirm again.
  await sql`UPDATE app.user_account SET email_confirmed = false WHERE id = ${id}`;
  await call(emailConfirmations.POST, "POST", "/api/v1/auth/email-confirmations", { body: { email } });
  await sql`UPDATE app.user_account SET email_confirmed = true WHERE id = ${id}`;

  await sql`
    INSERT INTO app.subscription (id, account_id, status, provider, period_start_at, period_end_at)
    VALUES (${randomUUID()}, ${id}, 'ACTIVE', 'simulated', now(), now() + interval '30 days')`;
  const habitId = randomUUID();
  await sql`
    INSERT INTO app.habit (id, account_id, name, unit, goal, start_date, change_seq)
    VALUES (${habitId}, ${id}, 'Leitura', 'páginas', 15, current_date - 10, 1)`;
  await sql`
    INSERT INTO app.habit_goal_history (id, habit_id, account_id, goal, unit, valid_from, valid_until)
    VALUES (${randomUUID()}, ${habitId}, ${id}, 10, 'páginas', now() - interval '10 days', now() - interval '1 day'),
           (${randomUUID()}, ${habitId}, ${id}, 15, 'páginas', now() - interval '1 day', NULL)`;
  for (const daysAgo of [0, 1]) {
    await sql`
      INSERT INTO app.habit_log (id, habit_id, account_id, record_date, status, source, declared_at, created_at, updated_at, change_seq)
      VALUES (${randomUUID()}, ${habitId}, ${id}, current_date - ${daysAgo}::int, 'DONE', 'WEB', now(), now(), now(), ${daysAgo + 2})`;
  }
  await sql`
    INSERT INTO app.sync_tombstone (account_id, entity_type, entity_id, reason, version, change_seq)
    VALUES (${id}, 'HABIT', ${randomUUID()}, 'DELETED', 2, 4)`;
  await sql`
    INSERT INTO app.data_export_request (id, account_id, status, expires_at, file_bytes)
    VALUES (${randomUUID()}, ${id}, 'READY', now() + interval '7 days', ${Buffer.from([1, 2, 3])}),
           (${randomUUID()}, ${id}, 'FAILED', now() + interval '7 days', NULL)`;
  return { id, accessToken };
}

describe("DELETE /me", () => {
  it("removes every row of the account and keeps every row of other accounts", async () => {
    // A new table with account data must be added to ACCOUNT_TABLES, so this test keeps covering it.
    const columns = await harness.database.client<{ table: string }[]>`
      SELECT 'app.' || table_name AS table FROM information_schema.columns
      WHERE table_schema = 'app' AND column_name = 'account_id'`;
    expect(columns.map((row) => row.table).sort()).toEqual(
      Object.keys(ACCOUNT_TABLES).filter((table) => table !== "app.user_account").sort(),
    );

    const deleted = await populateAccount("deleted-account@example.com");
    const kept = await populateAccount("kept-account@example.com");
    const countsA = await countsFor(deleted.id);
    const countsB = await countsFor(kept.id);
    const totals = await totalCounts();
    // The fixture must reach every table, or the assertions below would prove nothing for that table.
    for (const [table, count] of Object.entries(countsA)) {
      expect(count, table).toBeGreaterThan(0);
    }
    expect(countsB).toEqual(countsA);

    const response = await call(me.DELETE, "DELETE", "/api/v1/me", { token: deleted.accessToken, body: { password: PASSWORD } });
    expect(response.status).toBe(204);

    for (const [table, count] of Object.entries(await countsFor(deleted.id))) {
      expect(count, table).toBe(0);
    }
    expect(await countsFor(kept.id)).toEqual(countsB);
    const expectedTotals = Object.fromEntries(Object.entries(totals).map(([table, total]) => [table, total - countsA[table]]));
    expect(await totalCounts()).toEqual(expectedTotals);

    // The deleted account's token no longer opens anything.
    expect((await call(me.GET, "GET", "/api/v1/me", { token: deleted.accessToken })).status).toBe(401);
    expect((await call(me.GET, "GET", "/api/v1/me", { token: kept.accessToken })).status).toBe(200);
  });
});
