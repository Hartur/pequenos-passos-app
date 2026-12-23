import { randomUUID } from "node:crypto";
import { eq } from "drizzle-orm";
import { afterAll, beforeAll, beforeEach, describe, expect, it } from "vitest";
import { userAccountInApp } from "@/server/db/schema";
import { createTestDatabase, type TestDatabase } from "../support/database";

// These tests use the application's client factory (postgres.js with
// `prepare: false`) against PostgreSQL 18. They prove the locking and isolation
// semantics the services rely on when statements are not prepared; they do not
// go through a transaction-mode pooler such as Supabase's Supavisor.

const LOCK_NOT_AVAILABLE = "55P03";

let database: TestDatabase;
let accountId: string;

beforeAll(async () => {
  database = await createTestDatabase();
});

afterAll(async () => {
  await database?.drop();
});

beforeEach(async () => {
  await database.truncate();
  accountId = randomUUID();
  await database.db.insert(userAccountInApp).values({
    id: accountId,
    email: `${accountId}@example.test`,
    passwordHash: "not-a-real-hash",
    displayName: "Original",
  });
});

describe("migrated schema", () => {
  it("has every table of schema app", async () => {
    const tables = await database.client<{ tablename: string }[]>`
      SELECT tablename FROM pg_tables WHERE schemaname = 'app' ORDER BY tablename`;

    expect(tables.map((row) => row.tablename)).toEqual([
      "data_export_request",
      "email_confirmation_token",
      "habit",
      "habit_goal_history",
      "habit_log",
      "password_reset_token",
      "refresh_token",
      "subscription",
      "sync_tombstone",
      "user_account",
    ]);
  });
});

describe("SELECT ... FOR UPDATE with prepare: false", () => {
  it("blocks a concurrent transaction on the same row until commit", async () => {
    const { client: sql } = database;

    await sql.begin(async (holder) => {
      const locked = await holder`SELECT id FROM app.user_account WHERE id = ${accountId} FOR UPDATE`;
      expect(locked).toHaveLength(1);

      const concurrent = sql.begin(async (other) => {
        await other`SET LOCAL lock_timeout = '300ms'`;
        await other`SELECT id FROM app.user_account WHERE id = ${accountId} FOR UPDATE`;
      });
      await expect(concurrent).rejects.toMatchObject({ code: LOCK_NOT_AVAILABLE });

      const skipped = await sql.begin(
        async (other) => other`SELECT id FROM app.user_account WHERE id = ${accountId} FOR UPDATE SKIP LOCKED`,
      );
      expect(skipped).toHaveLength(0);
    });

    const afterCommit = await sql.begin(async (other) => {
      await other`SET LOCAL lock_timeout = '300ms'`;
      return other`SELECT id FROM app.user_account WHERE id = ${accountId} FOR UPDATE`;
    });
    expect(afterCommit).toHaveLength(1);
  });

  it("works through Drizzle's for('update') inside a transaction", async () => {
    await database.db.transaction(async (tx) => {
      const rows = await tx
        .select({ id: userAccountInApp.id })
        .from(userAccountInApp)
        .where(eq(userAccountInApp.id, accountId))
        .for("update");
      expect(rows).toEqual([{ id: accountId }]);

      const concurrent = database.client.begin(async (other) => {
        await other`SET LOCAL lock_timeout = '300ms'`;
        await other`UPDATE app.user_account SET display_name = 'Outro' WHERE id = ${accountId}`;
      });
      await expect(concurrent).rejects.toMatchObject({ code: LOCK_NOT_AVAILABLE });
    });
  });
});

describe("REPEATABLE READ with prepare: false", () => {
  it("keeps a stable snapshot while another transaction commits", async () => {
    const { client: sql } = database;

    await sql.begin("isolation level repeatable read", async (tx) => {
      const [level] = await tx<{ transaction_isolation: string }[]>`SHOW transaction_isolation`;
      expect(level.transaction_isolation).toBe("repeatable read");

      const [before] = await tx`SELECT display_name FROM app.user_account WHERE id = ${accountId}`;
      await sql`UPDATE app.user_account SET display_name = 'Alterado' WHERE id = ${accountId}`;
      const [after] = await tx`SELECT display_name FROM app.user_account WHERE id = ${accountId}`;

      expect(before.display_name).toBe("Original");
      expect(after.display_name).toBe("Original");
    });

    const [current] = await sql`SELECT display_name FROM app.user_account WHERE id = ${accountId}`;
    expect(current.display_name).toBe("Alterado");
  });

  it("differs from the default READ COMMITTED, which sees the committed change", async () => {
    const { client: sql } = database;

    await sql.begin(async (tx) => {
      await tx`SELECT display_name FROM app.user_account WHERE id = ${accountId}`;
      await sql`UPDATE app.user_account SET display_name = 'Alterado' WHERE id = ${accountId}`;
      const [after] = await tx`SELECT display_name FROM app.user_account WHERE id = ${accountId}`;

      expect(after.display_name).toBe("Alterado");
    });
  });
});
