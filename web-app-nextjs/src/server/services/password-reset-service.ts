import "server-only";
import { eq } from "drizzle-orm";
import { isAcceptablePassword } from "@/domain/account/password-policy";
import { hashPassword } from "@/server/auth/password-hasher";
import { passwordResetTokenInApp, userAccountInApp } from "@/server/db/schema";
import { ApiError } from "@/server/http/api-error";
import { passwordResetMessage } from "@/server/mail/account-emails";
import { findAccountByEmail, normalizeEmail, revokeAllRefreshTokens } from "./account-store";
import type { AuthDependencies } from "./auth-dependencies";
import { invalidPassword } from "./auth-errors";
import { consumeCode, invalidateUnusedCodes, issueCode, mayIssueCode } from "./verification-code-store";

const table = passwordResetTokenInApp;

function invalidCode(): ApiError {
  return new ApiError(400, "INVALID_PASSWORD_RESET_CODE", "O código de redefinição é inválido ou expirou.");
}

/**
 * Issues a new code and invalidates earlier unused ones. Unknown e-mails,
 * requests before the resend wait and requests over the limits do nothing, so
 * the response is the same whether or not the account exists. The e-mail goes
 * out after the commit, without delaying the response.
 */
export async function requestPasswordReset(deps: AuthDependencies, email: string): Promise<void> {
  const now = new Date();
  const mails = await deps.db.transaction(async (tx) => {
    const account = await findAccountByEmail(tx, normalizeEmail(email), true);
    if (account === undefined || !(await mayIssueCode(tx, table, account.id, now))) {
      return [];
    }
    await invalidateUnusedCodes(tx, table, account.id, now);
    const code = await issueCode(tx, table, account.id, now);
    return [{ purpose: "password-reset" as const, message: passwordResetMessage(account.email, code, deps.webBaseUrl) }];
  });
  deps.sendAfterResponse(mails);
}

/**
 * Changes the password when the code matches the account's latest unused
 * code, and revokes every session. The password is validated first, so an
 * invalid password never uses up an attempt; a wrong code is counted and
 * committed before the error is answered.
 */
export async function confirmPasswordReset(deps: AuthDependencies, email: string, code: string, newPassword: string): Promise<void> {
  if (!isAcceptablePassword(newPassword)) {
    throw invalidPassword();
  }
  const now = new Date();
  const changed = await deps.db.transaction(async (tx) => {
    const account = await findAccountByEmail(tx, normalizeEmail(email), true);
    if (account === undefined || !(await consumeCode(tx, table, account.id, code, now))) {
      return false;
    }
    const passwordHash = await hashPassword(newPassword);
    await tx
      .update(userAccountInApp)
      .set({ passwordHash, updatedAt: now.toISOString() })
      .where(eq(userAccountInApp.id, account.id));
    await revokeAllRefreshTokens(tx, account.id, now);
    return true;
  });
  if (!changed) {
    throw invalidCode();
  }
}
