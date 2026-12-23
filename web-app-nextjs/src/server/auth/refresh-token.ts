import "server-only";
import { createHash, randomBytes } from "node:crypto";

/** Refresh sessions last 30 days, as in Spring. */
export const REFRESH_TOKEN_SECONDS = 2_592_000;

/** 32 random bytes in unpadded Base64url, like Spring's `newRefreshToken`. */
export function newRefreshToken(): string {
  return randomBytes(32).toString("base64url");
}

/** SHA-256 of the UTF-8 token in lowercase hex: the value of `refresh_token.token_hash` in both APIs. */
export function hashRefreshToken(token: string): string {
  return createHash("sha256").update(token, "utf8").digest("hex");
}

export function refreshTokenExpiry(now: Date = new Date()): Date {
  return new Date(now.getTime() + REFRESH_TOKEN_SECONDS * 1000);
}
