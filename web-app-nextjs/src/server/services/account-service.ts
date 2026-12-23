import "server-only";
import { eq } from "drizzle-orm";
import { applyProfileUpdate } from "@/domain/account/account-profile-policy";
import { verifyPassword } from "@/server/auth/password-hasher";
import { userAccountInApp } from "@/server/db/schema";
import { toInstantJson } from "@/server/http/instant";
import { findAccountById, revokeAllRefreshTokens, type AccountRow } from "./account-store";
import type { AuthDependencies } from "./auth-dependencies";
import { invalidCredentials, withProfileErrors } from "./auth-errors";

/** Body of `GET /me` and `PUT /me`, field for field as Spring's AccountResponse. */
export interface AccountResponse {
  id: string;
  email: string;
  displayName: string | null;
  timezone: string;
  emailConfirmed: boolean;
  createdAt: string;
  updatedAt: string;
}

export function toAccountResponse(account: AccountRow): AccountResponse {
  return {
    id: account.id,
    email: account.email,
    displayName: account.displayName,
    timezone: account.timezone,
    emailConfirmed: account.emailConfirmed,
    createdAt: toInstantJson(account.createdAt),
    updatedAt: toInstantJson(account.updatedAt),
  };
}

async function requireExisting(deps: AuthDependencies, accountId: string): Promise<AccountRow> {
  const account = await findAccountById(deps.db, accountId);
  if (account === undefined) {
    throw invalidCredentials();
  }
  return account;
}

export async function getAccount(deps: AuthDependencies, accountId: string): Promise<AccountResponse> {
  return toAccountResponse(await requireExisting(deps, accountId));
}

/** Partial update: a null field keeps its value; rules from the account profile policy. */
export async function updateProfile(
  deps: AuthDependencies,
  accountId: string,
  displayName: string | null | undefined,
  timezone: string | null | undefined,
): Promise<AccountResponse> {
  return deps.db.transaction(async (tx) => {
    const [account] = await tx.select().from(userAccountInApp).where(eq(userAccountInApp.id, accountId)).limit(1).for("update");
    if (account === undefined) {
      throw invalidCredentials();
    }
    const updated = withProfileErrors(() =>
      applyProfileUpdate({ displayName: account.displayName, timezone: account.timezone }, displayName, timezone),
    );
    const [saved] = await tx
      .update(userAccountInApp)
      .set({ displayName: updated.displayName, timezone: updated.timezone, updatedAt: new Date().toISOString() })
      .where(eq(userAccountInApp.id, accountId))
      .returning();
    return toAccountResponse(saved);
  });
}

/**
 * Deletes the account after checking the password. The foreign keys cascade,
 * so habits, logs, goal history, sync tombstones, subscription, data exports,
 * codes and sessions of this account go with it, and nothing else.
 */
export async function deleteAccount(deps: AuthDependencies, accountId: string, password: string): Promise<void> {
  const account = await requireExisting(deps, accountId);
  if (!(await verifyPassword(password, account.passwordHash))) {
    throw invalidCredentials();
  }
  await deps.db.transaction(async (tx) => {
    await revokeAllRefreshTokens(tx, accountId, new Date());
    await tx.delete(userAccountInApp).where(eq(userAccountInApp.id, accountId));
  });
}
