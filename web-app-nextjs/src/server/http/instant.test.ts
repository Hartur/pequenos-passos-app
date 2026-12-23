import { describe, expect, it } from "vitest";
import { z } from "zod";
import { emailField, isEmailAddress, jsonText } from "./body-schemas";
import { dateToInstantJson, parseDbTimestamp, toInstantJson } from "./instant";

describe("toInstantJson", () => {
  it("writes UTC ISO-8601 with the fraction in groups of three digits, like Jackson", () => {
    expect(toInstantJson("2026-12-22 10:15:30.123456+00")).toBe("2026-12-22T10:15:30.123456Z");
    expect(toInstantJson("2026-12-22 10:15:30.12+00")).toBe("2026-12-22T10:15:30.120Z");
    expect(toInstantJson("2026-12-22 10:15:30+00")).toBe("2026-12-22T10:15:30Z");
    expect(toInstantJson("2026-12-22 07:15:30.5-03")).toBe("2026-12-22T10:15:30.500Z");
    expect(toInstantJson("2026-12-22 15:45:30.000001+05:30")).toBe("2026-12-22T10:15:30.000001Z");
  });

  it("parses database timestamps and formats dates", () => {
    expect(parseDbTimestamp("2026-12-22 10:15:30.123456+00").toISOString()).toBe("2026-12-22T10:15:30.123Z");
    expect(dateToInstantJson(new Date("2026-12-22T10:15:30.120Z"))).toBe("2026-12-22T10:15:30.120Z");
    expect(dateToInstantJson(new Date("2026-12-22T10:15:30.000Z"))).toBe("2026-12-22T10:15:30Z");
    expect(() => toInstantJson("not a timestamp")).toThrow();
  });
});

describe("body schemas", () => {
  it("accepts what Hibernate @Email accepts", () => {
    for (const value of ["ana@example.com", "a@localhost", "a.b+c@sub.example.com.br", "ana@exämple.com", "", "x@[127.0.0.1]"]) {
      expect(isEmailAddress(value), value).toBe(true);
    }
    for (const value of ["not-an-email", "@example.com", "ana@", "a..b@example.com", "ana@-example.com", "ana@example.com.", " ana@example.com"]) {
      expect(isEmailAddress(value), value).toBe(false);
    }
  });

  it("binds numbers and booleans as text, like Jackson", () => {
    expect(jsonText().parse(123)).toBe("123");
    expect(jsonText().parse(true)).toBe("true");
    expect(jsonText().safeParse({}).success).toBe(false);
    expect(z.object({ email: emailField() }).safeParse({ email: 123 }).success).toBe(false);
  });

  it("limits e-mails to 254 characters", () => {
    const long = `${"a".repeat(64)}@${"b".repeat(63)}.${"c".repeat(63)}.${"d".repeat(61)}.com`;
    expect(long.length).toBeGreaterThan(254);
    expect(emailField().safeParse(long).success).toBe(false);
  });
});
