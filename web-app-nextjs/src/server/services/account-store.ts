import "server-only";
import { and, eq, isNull } from "drizzle-orm";
import type { Database } from "@/server/db/client";
import { refreshTokenInApp, userAccountInApp } from "@/server/db/schema";
import { javaTrim } from "@/domain/account/text";

/** A Drizzle database or an open transaction. */
export type Executor = Database | Parameters<Parameters<Database["transaction"]>[0]>[0];

export type AccountRow = typeof userAccountInApp.$inferSelect;

/** Spring's normalization: Java trim and lowercase (locale-independent). */
export function normalizeEmail(email: string): string {
  return javaTrim(email).toLowerCase();
}

export async function findAccountByEmail(db: Executor, email: string, lock = false): Promise<AccountRow | undefined> {
  const query = db.select().from(userAccountInApp).where(eq(userAccountInApp.email, email)).limit(1);
  const [account] = lock ? await query.for("update") : await query;
  return account;
}

export async function findAccountById(db: Executor, accountId: string): Promise<AccountRow | undefined> {
  const [account] = await db.select().from(userAccountInApp).where(eq(userAccountInApp.id, accountId)).limit(1);
  return account;
}

/** Revokes every active refresh session of the account (password change, password reset, deletion). */
export async function revokeAllRefreshTokens(db: Executor, accountId: string, now: Date): Promise<void> {
  await db
    .update(refreshTokenInApp)
    .set({ revokedAt: now.toISOString() })
    .where(and(eq(refreshTokenInApp.accountId, accountId), isNull(refreshTokenInApp.revokedAt)));
}
