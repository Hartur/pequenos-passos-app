import { describe, expect, it } from "vitest";
import { enforceDatabaseTls, isLocalDatabaseHost } from "./tls";

describe("isLocalDatabaseHost", () => {
  it.each(["localhost", "LOCALHOST", "db.localhost", "127.0.0.1", "127.1.2.3", "[::1]", "database", "postgres-18"])(
    "treats %s as local",
    (host) => expect(isLocalDatabaseHost(host)).toBe(true),
  );

  it.each(["db.abc.supabase.co", "aws-0-sa-east-1.pooler.supabase.com", "10.0.0.5", "2130706433", "[fe80::1]", "localhost.example.com"])(
    "treats %s as remote",
    (host) => expect(isLocalDatabaseHost(host)).toBe(false),
  );
});

describe("enforceDatabaseTls", () => {
  it("leaves local URLs untouched, including sslmode=disable", () => {
    for (const url of ["postgres://u:p@localhost:5432/db", "postgres://u:p@127.0.0.1/db?sslmode=disable", "postgres://u:p@database/db"]) {
      expect(enforceDatabaseTls(url)).toEqual({ ok: true, url });
    }
  });

  it("adds sslmode=require to a remote URL without sslmode", () => {
    expect(enforceDatabaseTls("postgres://u:p@db.abc.supabase.co:6543/postgres")).toEqual({
      ok: true,
      url: "postgres://u:p@db.abc.supabase.co:6543/postgres?sslmode=require",
    });
  });

  it("keeps encrypted modes and refuses modes that may fall back to plain text", () => {
    for (const mode of ["require", "verify-ca", "verify-full"]) {
      const url = `postgres://u:p@db.abc.supabase.co/postgres?sslmode=${mode}`;
      expect(enforceDatabaseTls(url)).toEqual({ ok: true, url });
    }
    for (const mode of ["disable", "allow", "prefer", "no-verify"]) {
      const result = enforceDatabaseTls(`postgres://u:secret@db.abc.supabase.co/postgres?sslmode=${mode}`);
      expect(result.ok).toBe(false);
      expect(JSON.stringify(result)).not.toContain("secret");
    }
  });
});
