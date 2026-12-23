import { randomBytes } from "node:crypto";
import postgres from "postgres";
import { inject } from "vitest";
import { createDatabase } from "@/server/db/client";
import { withDatabase } from "./global-setup";

export interface TestDatabase extends ReturnType<typeof createDatabase> {
  url: string;
  /** Empties every table of schema `app`, for isolation between tests of a file. */
  truncate(): Promise<void>;
  /** Closes the connections and drops the database. */
  drop(): Promise<void>;
}

/**
 * Creates a fresh database cloned from the migrated template and connects to it
 * with the application's own client factory (`prepare: false`). Call it in
 * `beforeAll` and `drop()` in `afterAll`.
 */
export async function createTestDatabase(): Promise<TestDatabase> {
  const adminUrl = inject("adminDatabaseUrl");
  const template = inject("templateDatabase");
  const name = `test_${randomBytes(8).toString("hex")}`;

  const admin = postgres(adminUrl, { prepare: false, max: 1, onnotice: () => {} });
  try {
    await admin`CREATE DATABASE ${admin(name)} TEMPLATE ${admin(template)}`;
  } finally {
    await admin.end();
  }

  const url = withDatabase(adminUrl, name);
  const handle = createDatabase(url, { max: 4 });

  return {
    ...handle,
    url,
    async truncate() {
      const tables = await handle.client<{ tablename: string }[]>`
        SELECT tablename FROM pg_tables WHERE schemaname = 'app' AND tablename <> 'flyway_schema_history'`;
      if (tables.length === 0) {
        return;
      }
      const identifiers = tables.map(({ tablename }) => `app.${tablename}`);
      await handle.client`TRUNCATE ${handle.client(identifiers)} CASCADE`;
    },
    async drop() {
      await handle.client.end();
      const dropper = postgres(adminUrl, { prepare: false, max: 1, onnotice: () => {} });
      try {
        await dropper`DROP DATABASE IF EXISTS ${dropper(name)} WITH (FORCE)`;
      } finally {
        await dropper.end();
      }
    },
  };
}
