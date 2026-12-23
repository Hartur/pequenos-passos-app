// Copies the typed schema produced by `drizzle-kit pull` into src/server/db and
// discards the rest of the output (journal and a commented SQL snapshot), since
// the migrations belong to Flyway in backend-api/.
//
// drizzle-kit cannot introspect `bytea` yet and emits `unknown("column")` with a
// TODO comment; those columns are rewritten to the `bytea` custom type.
import { existsSync, readFileSync, rmSync, writeFileSync } from "node:fs";

const outDir = "drizzle-pull";
const header = "// Gerado por `npm run db:pull` a partir das migrações Flyway de backend-api/. Não edite à mão.\n";

if (!existsSync(`${outDir}/schema.ts`)) {
  console.error("drizzle-kit pull não gerou schema.ts.");
  process.exit(1);
}

let schema = readFileSync(`${outDir}/schema.ts`, "utf8");
const byteaPattern = /\t\/\/ TODO: failed to parse database type 'bytea'\n(\t\w+: )unknown\(/g;
const hasBytea = byteaPattern.test(schema);
schema = schema.replace(byteaPattern, "$1bytea(");
if (hasBytea) {
  schema = schema.replace(/^(import \{ sql \} from "drizzle-orm"\n)/m, '$1import { bytea } from "./custom-types"\n');
}
const unsupported = schema.match(/TODO: failed to parse database type '[^']+'/g);
if (unsupported) {
  console.error(`Tipos não suportados pelo drizzle-kit: ${unsupported.join(", ")}`);
  process.exit(1);
}
writeFileSync("src/server/db/schema.ts", header + schema);
console.log("src/server/db/schema.ts atualizado");

if (existsSync(`${outDir}/relations.ts`)) {
  writeFileSync("src/server/db/relations.ts", header + readFileSync(`${outDir}/relations.ts`, "utf8"));
  console.log("src/server/db/relations.ts atualizado");
}
rmSync(outDir, { recursive: true, force: true });
