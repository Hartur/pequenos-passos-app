import "server-only";
import postgres from "postgres";
import { drizzle } from "drizzle-orm/postgres-js";
import { getServerEnv } from "@/server/env";
import { enforceDatabaseTls } from "./tls";
import * as relations from "./relations";
import * as schema from "./schema";

const fullSchema = { ...schema, ...relations };

export type Database = ReturnType<typeof createDatabase>["db"];

export interface DatabaseOptions {
  max?: number;
}

/**
 * Creates a postgres.js client and its Drizzle instance.
 *
 * `prepare: false` keeps the client compatible with the Supabase pooler in
 * transaction mode, which does not support prepared statements. Values are
 * still sent as bind parameters, so queries stay parameterized.
 *
 * A remote host always uses TLS (`enforceDatabaseTls`): `sslmode=require` is
 * added when the URL has no `sslmode`, and a mode that may fall back to plain
 * text is refused. Local hosts (tests, compose.yaml) are left as they are.
 */
export function createDatabase(url: string, options: DatabaseOptions = {}) {
  const tls = enforceDatabaseTls(url);
  if (!tls.ok) {
    throw new Error(`Conexão com o banco recusada: ${tls.reason}.`);
  }
  const client = postgres(tls.url, {
    prepare: false,
    max: options.max ?? 5,
    connection: { application_name: "pequenos-passos-next" },
  });
  const db = drizzle({ client, schema: fullSchema, casing: "snake_case" });
  return { client, db };
}

type DatabaseHandle = ReturnType<typeof createDatabase>;

// Reused across hot reloads in development so connections are not leaked.
const globalForDatabase = globalThis as typeof globalThis & { pequenosPassosDatabase?: DatabaseHandle };

function getHandle(): DatabaseHandle {
  if (!globalForDatabase.pequenosPassosDatabase) {
    const env = getServerEnv();
    globalForDatabase.pequenosPassosDatabase = createDatabase(env.DATABASE_URL, { max: env.DATABASE_POOL_MAX });
  }
  return globalForDatabase.pequenosPassosDatabase;
}

/** Drizzle instance for the application, created on first use. */
export function getDb(): Database {
  return getHandle().db;
}

/** Raw postgres.js client, for tagged-template queries (always parameterized). */
export function getSql(): postgres.Sql {
  return getHandle().client;
}
