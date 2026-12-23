import { describe, expect, it } from "vitest";
import { InvalidEnvironmentError, parseServerEnv } from "./env";

const validUrl = "postgres://user:secret-password@localhost:5432/db";
const jwtSecret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
const required = { DATABASE_URL: validUrl, SECURITY_JWT_SECRET: jwtSecret };

describe("parseServerEnv", () => {
  it("accepts a valid environment and applies defaults", () => {
    const env = parseServerEnv(required);

    expect(env).toEqual({
      DATABASE_URL: validUrl,
      DATABASE_POOL_MAX: 5,
      SECURITY_JWT_SECRET: jwtSecret,
      SECURE_COOKIES: true,
      WEB_BASE_URL: "http://localhost:3000",
      MAIL_HOST: "localhost",
      MAIL_PORT: 1025,
      MAIL_SMTP_AUTH: false,
      MAIL_SMTP_STARTTLS: false,
      MAIL_FROM: "no-reply@pequenos-passos.app",
      DATA_EXPORT_RECOVERY_STALE_AFTER: 600_000,
      DATA_EXPORT_RECOVERY_FAIL_AFTER: 3_600_000,
    });
  });

  it("reads the data export recovery durations as Spring does and requires fail-after > stale-after", () => {
    const env = parseServerEnv({ ...required, DATA_EXPORT_RECOVERY_STALE_AFTER: "PT5M", DATA_EXPORT_RECOVERY_FAIL_AFTER: "2h" });
    expect(env.DATA_EXPORT_RECOVERY_STALE_AFTER).toBe(300_000);
    expect(env.DATA_EXPORT_RECOVERY_FAIL_AFTER).toBe(7_200_000);
    expect(captureError(() => parseServerEnv({ ...required, DATA_EXPORT_RECOVERY_STALE_AFTER: "soon" })).variables).toEqual([
      "DATA_EXPORT_RECOVERY_STALE_AFTER",
    ]);
    expect(captureError(() => parseServerEnv({ ...required, DATA_EXPORT_RECOVERY_STALE_AFTER: "-1m" })).variables).toEqual([
      "DATA_EXPORT_RECOVERY_STALE_AFTER",
    ]);
    expect(captureError(() => parseServerEnv({ ...required, DATA_EXPORT_RECOVERY_FAIL_AFTER: "10m" })).variables).toEqual([
      "DATA_EXPORT_RECOVERY_FAIL_AFTER",
    ]);
  });

  it("coerces the pool size", () => {
    expect(parseServerEnv({ ...required, DATABASE_POOL_MAX: "2" }).DATABASE_POOL_MAX).toBe(2);
  });

  it("reports missing and blank variables by name", () => {
    for (const value of [undefined, ""]) {
      const error = captureError(() => parseServerEnv({ ...required, DATABASE_URL: value }));

      expect(error).toBeInstanceOf(InvalidEnvironmentError);
      expect(error.variables).toEqual(["DATABASE_URL"]);
      expect(error.message).toContain("DATABASE_URL (ausente)");
    }
  });

  it("rejects a non-postgres URL without echoing its value", () => {
    const value = "mysql://user:secret-password@localhost/db";
    const error = captureError(() => parseServerEnv({ ...required, DATABASE_URL: value }));

    expect(error.variables).toEqual(["DATABASE_URL"]);
    expect(error.message).not.toContain("secret-password");
  });

  it("rejects an out-of-range pool size", () => {
    const error = captureError(() => parseServerEnv({ ...required, DATABASE_POOL_MAX: "0" }));

    expect(error.variables).toEqual(["DATABASE_POOL_MAX"]);
    expect(error.message).not.toContain("secret-password");
  });

  it("requires a Base64 JWT secret of at least 256 bits, like Spring, without echoing it", () => {
    const tooShort = Buffer.alloc(31, 7).toString("base64");
    for (const value of [undefined, "not base64!", tooShort]) {
      const error = captureError(() => parseServerEnv({ ...required, SECURITY_JWT_SECRET: value }));

      expect(error.variables).toEqual(["SECURITY_JWT_SECRET"]);
      if (value) {
        expect(error.message).not.toContain(value);
      }
    }
    expect(parseServerEnv({ ...required, SECURITY_JWT_SECRET: Buffer.alloc(32, 7).toString("base64") })).toBeTruthy();
  });

  it("strips the trailing slash of WEB_BASE_URL and rejects query strings and other schemes", () => {
    expect(parseServerEnv({ ...required, WEB_BASE_URL: "https://app.example.com/" }).WEB_BASE_URL).toBe(
      "https://app.example.com",
    );
    for (const value of ["javascript:alert(1)", "https://app.example.com/?next=x", "ftp://example.com"]) {
      expect(captureError(() => parseServerEnv({ ...required, WEB_BASE_URL: value })).variables).toEqual(["WEB_BASE_URL"]);
    }
  });

  it("parses the mail settings and rejects line breaks in the sender", () => {
    const env = parseServerEnv({ ...required, MAIL_PORT: "587", MAIL_SMTP_AUTH: "true", MAIL_SMTP_STARTTLS: "true" });

    expect(env).toMatchObject({ MAIL_PORT: 587, MAIL_SMTP_AUTH: true, MAIL_SMTP_STARTTLS: true });
    expect(captureError(() => parseServerEnv({ ...required, MAIL_FROM: "a@example.com\r\nBcc: x@example.com" })).variables).toEqual([
      "MAIL_FROM",
    ]);
    expect(captureError(() => parseServerEnv({ ...required, SECURE_COOKIES: "yes" })).variables).toEqual(["SECURE_COOKIES"]);
  });
});

function captureError(action: () => unknown): InvalidEnvironmentError {
  try {
    action();
  } catch (error) {
    if (error instanceof InvalidEnvironmentError) {
      return error;
    }
    throw error;
  }
  throw new Error("expected InvalidEnvironmentError");
}
