// TLS rule for database URLs, shared by the application client, drizzle.config.ts
// and scripts/db-migrate.mjs (which imports this file through Node's type
// stripping). Keep it free of imports and of TypeScript-only runtime syntax.

/** `sslmode` values that encrypt and are accepted for a remote host. */
const ENCRYPTED_MODES = new Set(["require", "verify-ca", "verify-full"]);

/**
 * Whether the host is reachable only from this machine or a private container
 * network: `localhost` (and `*.localhost`), loopback addresses, and single-label
 * names such as the `database` service of the root compose.yaml. Single labels
 * must start with a letter, so integer IP forms (`2130706433`) do not count.
 */
export function isLocalDatabaseHost(hostname: string): boolean {
  const host = hostname.toLowerCase();
  return (
    host === "localhost" ||
    host.endsWith(".localhost") ||
    host === "[::1]" ||
    /^127\.\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(host) ||
    /^[a-z][a-z0-9-]*$/.test(host)
  );
}

export type DatabaseTls =
  | { readonly ok: true; readonly url: string }
  | { readonly ok: false; readonly reason: string };

/**
 * Applies the TLS rule to a postgres:// URL. A local host is left as it is. A
 * remote host must use TLS: without `sslmode`, `sslmode=require` is added
 * (encrypted, without certificate verification, which Supabase needs unless
 * its CA is installed); `require`, `verify-ca` and `verify-full` are kept; any
 * other mode (`disable`, `allow`, `prefer`...) is refused, because it can fall
 * back to plain text.
 */
export function enforceDatabaseTls(rawUrl: string): DatabaseTls {
  let url: URL;
  try {
    url = new URL(rawUrl);
  } catch {
    return { ok: false, reason: "URL inválida" };
  }
  if (isLocalDatabaseHost(url.hostname)) {
    return { ok: true, url: rawUrl };
  }
  // `sslmode` takes precedence over `ssl` in both postgres.js and pgjdbc.
  const mode = url.searchParams.get("sslmode");
  if (mode === null) {
    url.searchParams.set("sslmode", "require");
    return { ok: true, url: url.toString() };
  }
  if (!ENCRYPTED_MODES.has(mode)) {
    return { ok: false, reason: "host remoto exige TLS: use sslmode=require ou verify-full" };
  }
  return { ok: true, url: rawUrl };
}
