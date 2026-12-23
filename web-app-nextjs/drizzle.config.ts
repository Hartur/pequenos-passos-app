import { defineConfig } from "drizzle-kit";

// The schema belongs to the Flyway migrations in backend-api/. Drizzle only
// introspects it (`npm run db:pull`); never run `drizzle-kit generate/push/migrate`.
try {
  process.loadEnvFile(".env.local");
} catch {
  // No .env.local: rely on the variables already in the environment.
}

const url = process.env.DATABASE_URL;
if (!url) {
  throw new Error("Defina DATABASE_URL (veja .env.example).");
}

export default defineConfig({
  dialect: "postgresql",
  dbCredentials: { url },
  schemaFilter: ["app"],
  tablesFilter: ["!flyway_schema_history"],
  out: "./drizzle-pull",
});
