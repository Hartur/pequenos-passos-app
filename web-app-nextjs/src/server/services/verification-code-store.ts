import "server-only";
import { randomUUID } from "node:crypto";
import { and, desc, eq, gt, isNull } from "drizzle-orm";
import {
  CODE_VALIDITY_SECONDS,
  MAX_FAILED_ATTEMPTS,
  canIssueCode,
  codeMatches,
  generateCode,
  hashCode,
  resendAllowed,
} from "@/server/auth/verification-codes";
import { emailConfirmationTokenInApp, passwordResetTokenInApp } from "@/server/db/schema";
import { parseDbTimestamp } from "@/server/http/instant";
import type { Executor } from "./account-store";

/**
 * Persistence of the verification codes of one flow (e-mail confirmation or
 * password reset), shared because both tables and rules are the same. Callers
 * hold the account row lock (`FOR UPDATE`), which serializes the attempts.
 */
export type CodeTable = typeof emailConfirmationTokenInApp | typeof passwordResetTokenInApp;

const HOUR_MS = 3600 * 1000;
const DAY_MS = 24 * HOUR_MS;

/** Before the resend wait or over the hourly/daily limit no code is issued, and the current one stays valid. */
export async function mayIssueCode(db: Executor, table: CodeTable, accountId: string, now: Date): Promise<boolean> {
  const latest = await db
    .select({ createdAt: table.createdAt })
    .from(table)
    .where(eq(table.accountId, accountId))
    .orderBy(desc(table.createdAt))
    .limit(4);
  if (!resendAllowed(latest.map((row) => parseDbTimestamp(row.createdAt)), now)) {
    return false;
  }
  const lastHour = await db.$count(
    table,
    and(eq(table.accountId, accountId), gt(table.createdAt, new Date(now.getTime() - HOUR_MS).toISOString())),
  );
  const lastDay = await db.$count(
    table,
    and(eq(table.accountId, accountId), gt(table.createdAt, new Date(now.getTime() - DAY_MS).toISOString())),
  );
  return canIssueCode(Number(lastHour), Number(lastDay));
}

export async function invalidateUnusedCodes(db: Executor, table: CodeTable, accountId: string, now: Date): Promise<void> {
  await db
    .update(table)
    .set({ usedAt: now.toISOString() })
    .where(and(eq(table.accountId, accountId), isNull(table.usedAt)));
}

/** Stores a new code (only its hash) valid for 30 minutes and returns the code, to be e-mailed after commit. */
export async function issueCode(db: Executor, table: CodeTable, accountId: string, now: Date): Promise<string> {
  const code = generateCode();
  const id = randomUUID();
  await db.insert(table).values({
    id,
    accountId,
    tokenHash: hashCode(id, code),
    expiresAt: new Date(now.getTime() + CODE_VALIDITY_SECONDS * 1000).toISOString(),
    createdAt: now.toISOString(),
  });
  return code;
}

/**
 * Checks the code against the account's latest unused code and uses it up on
 * success. A wrong code counts as a failed attempt, and the last allowed
 * attempt invalidates the code. Returns whether the code was accepted; the
 * caller commits in both cases, so the failed attempt is kept.
 */
export async function consumeCode(db: Executor, table: CodeTable, accountId: string, code: string, now: Date): Promise<boolean> {
  const [token] = await db
    .select()
    .from(table)
    .where(and(eq(table.accountId, accountId), isNull(table.usedAt)))
    .orderBy(desc(table.createdAt))
    .limit(1);
  if (token === undefined || parseDbTimestamp(token.expiresAt).getTime() <= now.getTime()) {
    return false;
  }
  if (!codeMatches(token.id, code, token.tokenHash)) {
    const failedAttempts = token.failedAttempts + 1;
    await db
      .update(table)
      .set({ failedAttempts, usedAt: failedAttempts >= MAX_FAILED_ATTEMPTS ? now.toISOString() : null })
      .where(eq(table.id, token.id));
    return false;
  }
  await db.update(table).set({ usedAt: now.toISOString() }).where(eq(table.id, token.id));
  return true;
}
