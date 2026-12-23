import { describe, expect, it } from "vitest";
import { InvalidEnvironmentError, parseServerEnv } from "./env";

const validUrl = "postgres://user:secret-password@localhost:5432/db";

describe("parseServerEnv", () => {
  it("accepts a valid environment and applies defaults", () => {
    const env = parseServerEnv({ DATABASE_URL: validUrl });

    expect(env).toEqual({ DATABASE_URL: validUrl, DATABASE_POOL_MAX: 5 });
  });

  it("coerces the pool size", () => {
    expect(parseServerEnv({ DATABASE_URL: validUrl, DATABASE_POOL_MAX: "2" }).DATABASE_POOL_MAX).toBe(2);
  });

  it("reports missing and blank variables by name", () => {
    for (const value of [undefined, ""]) {
      const error = captureError(() => parseServerEnv({ DATABASE_URL: value }));

      expect(error).toBeInstanceOf(InvalidEnvironmentError);
      expect(error.variables).toEqual(["DATABASE_URL"]);
      expect(error.message).toContain("DATABASE_URL (ausente)");
    }
  });

  it("rejects a non-postgres URL without echoing its value", () => {
    const value = "mysql://user:secret-password@localhost/db";
    const error = captureError(() => parseServerEnv({ DATABASE_URL: value }));

    expect(error.variables).toEqual(["DATABASE_URL"]);
    expect(error.message).not.toContain("secret-password");
  });

  it("rejects an out-of-range pool size", () => {
    const error = captureError(() => parseServerEnv({ DATABASE_URL: validUrl, DATABASE_POOL_MAX: "0" }));

    expect(error.variables).toEqual(["DATABASE_POOL_MAX"]);
    expect(error.message).not.toContain("secret-password");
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
