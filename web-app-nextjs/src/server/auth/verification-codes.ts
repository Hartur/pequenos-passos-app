import "server-only";
import { createHash, randomInt, timingSafeEqual } from "node:crypto";

/**
 * Short numeric codes for e-mail confirmation and password reset, as in
 * Spring's VerificationCodes. Only a hash salted with the token id is stored,
 * and a code is always checked against one account's latest token, never used
 * to find the account.
 */
export const MAX_FAILED_ATTEMPTS = 5;
/** Codes an account may receive per flow; each code allows MAX_FAILED_ATTEMPTS guesses, so this caps guessing. */
export const MAX_CODES_PER_HOUR = 5;
export const MAX_CODES_PER_DAY = 10;
export const CODE_VALIDITY_SECONDS = 1800;

/** Minimum wait after the 1st, 2nd, 3rd and every later code of a sequence. */
const RESEND_WAITS_MS = [30_000, 60_000, 300_000, 600_000];
/** A pause longer than this ends the sequence, so the wait starts over at the shortest one. */
const RESEND_RESET_MS = 5 * 3600 * 1000;

const CODE_PATTERN = /^\d{5}$/;

/** Whether another code may be issued, given how many the account received in the last hour and the last 24 hours. */
export function canIssueCode(issuedInLastHour: number, issuedInLastDay: number): boolean {
  return issuedInLastHour < MAX_CODES_PER_HOUR && issuedInLastDay < MAX_CODES_PER_DAY;
}

/** Whether enough time passed to send another code, given when the latest ones were issued, newest first. */
export function resendAllowed(issuedLatestFirst: readonly Date[], now: Date): boolean {
  if (issuedLatestFirst.length === 0) {
    return true;
  }
  const elapsed = now.getTime() - issuedLatestFirst[0].getTime();
  if (elapsed > RESEND_RESET_MS) {
    return true;
  }
  let sent = 1;
  while (
    sent < Math.min(issuedLatestFirst.length, RESEND_WAITS_MS.length) &&
    issuedLatestFirst[sent - 1].getTime() - issuedLatestFirst[sent].getTime() <= RESEND_RESET_MS
  ) {
    sent++;
  }
  return elapsed >= RESEND_WAITS_MS[sent - 1];
}

/** A uniformly random code from 00000 to 99999, from the operating system's secure source. */
export function generateCode(): string {
  return String(randomInt(100_000)).padStart(5, "0");
}

/** SHA-256 of `<tokenId>:<code>` in lowercase hex, the value Spring stores in `token_hash`. */
export function hashCode(tokenId: string, code: string): string {
  return createHash("sha256").update(`${tokenId.toLowerCase()}:${code}`, "utf8").digest("hex");
}

/** Compares in constant time; anything but five digits never matches. */
export function codeMatches(tokenId: string, code: string, storedHash: string): boolean {
  if (!CODE_PATTERN.test(code)) {
    return false;
  }
  const expected = Buffer.from(hashCode(tokenId, code), "ascii");
  const stored = Buffer.from(storedHash, "ascii");
  return expected.length === stored.length && timingSafeEqual(expected, stored);
}
