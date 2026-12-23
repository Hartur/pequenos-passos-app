// Applies the Flyway migrations owned by backend-api/ with the official Flyway
// Docker image, using the same settings as backend-api (schema `app`).
// Usage: npm run db:migrate [-- <flyway command>]   (default command: migrate)
import { execFileSync } from "node:child_process";
import { platform } from "node:os";
import { fileURLToPath } from "node:url";
import { enforceDatabaseTls } from "../src/server/db/tls.ts";

const FLYWAY_IMAGE = "flyway/flyway:12.4.0"; // same Flyway version as backend-api (Spring Boot 4.1)
const ALLOWED_COMMANDS = new Set(["migrate", "info", "validate"]);
const ALLOWED_QUERY_PARAMETERS = new Set(["sslmode"]);

const migrationsDir = fileURLToPath(
  new URL("../../backend-api/src/main/resources/db/migration", import.meta.url),
);

const command = process.argv[2] ?? "migrate";
if (!ALLOWED_COMMANDS.has(command)) {
  fail(`Comando do Flyway não permitido: use ${[...ALLOWED_COMMANDS].join(", ")}.`);
}

const rawUrl = process.env.MIGRATION_DATABASE_URL || process.env.DATABASE_URL;
if (!rawUrl) {
  fail("Defina MIGRATION_DATABASE_URL ou DATABASE_URL (veja .env.example).");
}

// A remote host must use TLS: sslmode=require is added when absent, and modes
// that may fall back to plain text (pgjdbc defaults to `prefer`) are refused.
const tls = enforceDatabaseTls(rawUrl);
if (!tls.ok) {
  fail(`URL do banco recusada: ${tls.reason}.`);
}
let url;
try {
  url = new URL(tls.url);
} catch {
  fail("A URL do banco é inválida.");
}
if (url.protocol !== "postgres:" && url.protocol !== "postgresql:") {
  fail("A URL do banco deve começar com postgres:// ou postgresql://.");
}

const useHostNetwork = platform() === "linux";
const isLocalHost = ["localhost", "127.0.0.1", "[::1]"].includes(url.hostname);
const host = !useHostNetwork && isLocalHost ? "host.docker.internal" : url.hostname;
const port = url.port || "5432";
const database = decodeURIComponent(url.pathname.slice(1));
if (!/^[A-Za-z0-9_-]+$/.test(database)) {
  fail("Nome de banco inválido na URL.");
}

const jdbcParameters = new URLSearchParams();
for (const [key, value] of url.searchParams) {
  if (ALLOWED_QUERY_PARAMETERS.has(key)) {
    jdbcParameters.set(key, value);
  }
}
const query = jdbcParameters.size > 0 ? `?${jdbcParameters}` : "";
const jdbcUrl = `jdbc:postgresql://${host}:${port}/${database}${query}`;

// Credentials go through environment variables, never as command-line arguments.
const childEnv = {
  ...process.env,
  FLYWAY_URL: jdbcUrl,
  FLYWAY_USER: decodeURIComponent(url.username),
  FLYWAY_PASSWORD: decodeURIComponent(url.password),
};

// The migrations are copied into the container with `docker cp` instead of a
// bind mount, which SELinux hosts (Fedora, RHEL) would block without relabeling
// the repository files.
const createArgs = [
  "create",
  ...(useHostNetwork ? ["--network", "host"] : []),
  "-e",
  "FLYWAY_URL",
  "-e",
  "FLYWAY_USER",
  "-e",
  "FLYWAY_PASSWORD",
  FLYWAY_IMAGE,
  "-locations=filesystem:/flyway/sql",
  "-schemas=app",
  "-defaultSchema=app",
  command,
];

console.log(`Flyway ${command} em ${host}:${port}/${database} (schema app)`);
let containerId;
try {
  containerId = execFileSync("docker", createArgs, { env: childEnv, encoding: "utf8" }).trim();
  execFileSync("docker", ["cp", `${migrationsDir}/.`, `${containerId}:/flyway/sql`], { stdio: "inherit" });
  execFileSync("docker", ["start", "--attach", containerId], { stdio: "inherit" });
  const exitCode = execFileSync("docker", ["inspect", "--format", "{{.State.ExitCode}}", containerId], {
    encoding: "utf8",
  }).trim();
  if (exitCode !== "0") {
    throw new Error(exitCode);
  }
} catch {
  process.exitCode = 1;
  console.error("O Flyway terminou com erro (veja a saída acima).");
} finally {
  if (containerId) {
    execFileSync("docker", ["rm", "--force", containerId], { stdio: "ignore" });
  }
}

function fail(message) {
  console.error(message);
  process.exit(1);
}
