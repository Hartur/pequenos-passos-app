import { readdirSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import type postgres from "postgres";

const MIGRATIONS_DIR = fileURLToPath(
  new URL("../../../backend-api/src/main/resources/db/migration", import.meta.url),
);

interface Migration {
  version: number;
  file: string;
}

/** Lists the Flyway versioned migrations ordered by numeric version (V10 after V9). */
export function listMigrations(): Migration[] {
  return readdirSync(MIGRATIONS_DIR)
    .map((file) => ({ file, match: /^V(\d+)__.+\.sql$/.exec(file) }))
    .filter((entry): entry is { file: string; match: RegExpExecArray } => entry.match !== null)
    .map(({ file, match }) => ({ version: Number(match[1]), file }))
    .sort((a, b) => a.version - b.version);
}

/**
 * Applies the backend-api migrations, one transaction each, with `search_path`
 * set to `app` like Flyway's `defaultSchema`. `sql.unsafe` is acceptable only
 * here: the text comes from trusted files of the repository, never from input.
 */
export async function applyMigrations(sql: postgres.Sql): Promise<void> {
  for (const migration of listMigrations()) {
    const text = readFileSync(`${MIGRATIONS_DIR}/${migration.file}`, "utf8");
    await sql.begin(async (tx) => {
      await tx`SET LOCAL search_path TO app`;
      await tx.unsafe(text);
    });
  }
}
