import postgres from "postgres";
import type { TestProject } from "vitest/node";
import { applyMigrations } from "./migrations";

export const TEMPLATE_DATABASE = "pequenos_passos_template";

declare module "vitest" {
  export interface ProvidedContext {
    adminDatabaseUrl: string;
    templateDatabase: string;
  }
}

/**
 * Starts one PostgreSQL 18 container for the whole run and builds a template
 * database with the migrations applied; each test file clones it (see
 * `createTestDatabase`).
 */
export default async function setup(project: TestProject) {
  // Ryuk (the container reaper) mounts the Docker socket, which SELinux hosts
  // such as Fedora block unless the container is privileged. Testcontainers for
  // Java defaults to privileged; Node does not. Override with the variable.
  process.env.TESTCONTAINERS_RYUK_PRIVILEGED ??= "true";
  const { PostgreSqlContainer } = await import("@testcontainers/postgresql");

  const container = await new PostgreSqlContainer(process.env.TEST_POSTGRES_IMAGE ?? "postgres:18").start();
  const adminUrl = container.getConnectionUri();

  const admin = postgres(adminUrl, { prepare: false, max: 1, onnotice: () => {} });
  await admin`CREATE DATABASE ${admin(TEMPLATE_DATABASE)}`;
  await admin.end();

  const templateUrl = withDatabase(adminUrl, TEMPLATE_DATABASE);
  const template = postgres(templateUrl, { prepare: false, max: 1, onnotice: () => {} });
  try {
    await applyMigrations(template);
  } finally {
    await template.end();
  }

  project.provide("adminDatabaseUrl", adminUrl);
  project.provide("templateDatabase", TEMPLATE_DATABASE);

  return async () => {
    await container.stop();
  };
}

export function withDatabase(url: string, database: string): string {
  const parsed = new URL(url);
  parsed.pathname = `/${database}`;
  return parsed.toString();
}
