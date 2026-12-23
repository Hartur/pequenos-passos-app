import { createHash } from "node:crypto";
import { describe, expect, it } from "vitest";
import {
  canIssueCode,
  codeMatches,
  generateCode,
  hashCode,
  resendAllowed,
} from "./verification-codes";

const NOW = new Date("2026-01-15T12:00:00Z");
const SECOND = 1000;
const MINUTE = 60 * SECOND;
const HOUR = 60 * MINUTE;

/** Issue times, latest first, one hour apart. */
function codes(latest: Date, count: number): Date[] {
  return Array.from({ length: count }, (_, index) => new Date(latest.getTime() - index * HOUR));
}

function expectWait(waitMs: number, sent: number) {
  expect(resendAllowed(codes(new Date(NOW.getTime() - waitMs + 1), sent), NOW), `before ${waitMs}`).toBe(false);
  expect(resendAllowed(codes(new Date(NOW.getTime() - waitMs), sent), NOW), `after ${waitMs}`).toBe(true);
}

// Port of VerificationCodesResendTests (backend-api).
describe("resend interval", () => {
  it("needs no wait for the first code", () => {
    expect(resendAllowed([], NOW)).toBe(true);
  });

  it("grows with each code and stays at ten minutes", () => {
    expectWait(30 * SECOND, 1);
    expectWait(MINUTE, 2);
    expectWait(5 * MINUTE, 3);
    expectWait(10 * MINUTE, 4);
    expectWait(10 * MINUTE, 7);
  });

  it("restarts the sequence when the last code is older than five hours", () => {
    const old = codes(new Date(NOW.getTime() - 5 * HOUR - 31 * SECOND), 4);
    expect(resendAllowed(old, NOW)).toBe(true);
    // The code sent after the pause starts over: only 30 seconds until the next one.
    expect(resendAllowed([new Date(NOW.getTime() - 30 * SECOND), ...old], NOW)).toBe(true);
  });
});

describe("issue limits", () => {
  it("allows at most 5 codes per hour and 10 per day", () => {
    expect(canIssueCode(4, 9)).toBe(true);
    expect(canIssueCode(5, 5)).toBe(false);
    expect(canIssueCode(0, 10)).toBe(false);
  });
});

describe("codes", () => {
  it("are five digits with leading zeros, spread over the whole range", () => {
    const generated = Array.from({ length: 2000 }, generateCode);
    expect(generated.every((code) => /^\d{5}$/.test(code))).toBe(true);
    expect(new Set(generated).size).toBeGreaterThan(1900);
    expect(generated.some((code) => code.startsWith("0"))).toBe(true);
  });

  it("are hashed like Spring: SHA-256 hex of '<token id>:<code>'", () => {
    const tokenId = "0f9d7c2e-5b7a-4c1e-9a3b-2d4e6f8a0b1c";
    const expected = createHash("sha256").update(`${tokenId}:00123`).digest("hex");

    expect(hashCode(tokenId, "00123")).toBe(expected);
    expect(hashCode(tokenId.toUpperCase(), "00123")).toBe(expected);
  });

  it("match only the exact five digits", () => {
    const tokenId = "0f9d7c2e-5b7a-4c1e-9a3b-2d4e6f8a0b1c";
    const stored = hashCode(tokenId, "00123");

    expect(codeMatches(tokenId, "00123", stored)).toBe(true);
    expect(codeMatches(tokenId, "00124", stored)).toBe(false);
    expect(codeMatches(tokenId, "123", stored)).toBe(false);
    expect(codeMatches(tokenId, "00123 ", stored)).toBe(false);
    expect(codeMatches("another-id", "00123", stored)).toBe(false);
    expect(codeMatches(tokenId, "00123", "old")).toBe(false);
  });
});
