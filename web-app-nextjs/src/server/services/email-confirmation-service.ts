import "server-only";
import { eq } from "drizzle-orm";
import { emailConfirmationTokenInApp, userAccountInApp } from "@/server/db/schema";
import { ApiError } from "@/server/http/api-error";
import { emailConfirmationMessage } from "@/server/mail/account-emails";
import type { OutgoingMail } from "@/server/mail/outbox";
import { findAccountByEmail, normalizeEmail, type Executor } from "./account-store";
import type { AuthDependencies } from "./auth-dependencies";
import { consumeCode, invalidateUnusedCodes, issueCode, mayIssueCode } from "./verification-code-store";

const table = emailConfirmationTokenInApp;

function invalidCode(): ApiError {
  return new ApiError(400, "INVALID_EMAIL_CONFIRMATION_CODE", "O código de confirmação é inválido ou expirou.");
}

/** Stores a new confirmation code; the returned e-mail is sent only after the transaction commits. */
export async function issueConfirmation(
  db: Executor,
  account: { id: string; email: string },
  webBaseUrl: string,
  now: Date,
): Promise<OutgoingMail> {
  const code = await issueCode(db, table, account.id, now);
  return { purpose: "email-confirmation", message: emailConfirmationMessage(account.email, code, webBaseUrl) };
}

/**
 * Issues a new code for an unconfirmed account and invalidates earlier unused
 * ones. Does nothing for unknown or already confirmed e-mails, before the
 * resend wait or over the limits, so the response never reveals which
 * e-mails have accounts.
 */
export async function resendEmailConfirmation(deps: AuthDependencies, email: string): Promise<void> {
  const now = new Date();
  const mails = await deps.db.transaction(async (tx) => {
    const account = await findAccountByEmail(tx, normalizeEmail(email), true);
    if (account === undefined || account.emailConfirmed || !(await mayIssueCode(tx, table, account.id, now))) {
      return [];
    }
    await invalidateUnusedCodes(tx, table, account.id, now);
    return [await issueConfirmation(tx, account, deps.webBaseUrl, now)];
  });
  deps.sendAfterResponse(mails);
}

/**
 * Confirms the e-mail when the code matches the account's latest unused code.
 * A wrong code is counted and committed before the error is answered.
 * Unknown e-mail, confirmed account, wrong, expired, used or invalidated
 * code all get the same answer.
 */
export async function confirmEmail(deps: AuthDependencies, email: string, code: string): Promise<void> {
  const now = new Date();
  const confirmed = await deps.db.transaction(async (tx) => {
    const account = await findAccountByEmail(tx, normalizeEmail(email), true);
    if (account === undefined || account.emailConfirmed) {
      return false;
    }
    if (!(await consumeCode(tx, table, account.id, code, now))) {
      return false;
    }
    await tx
      .update(userAccountInApp)
      .set({ emailConfirmed: true, updatedAt: now.toISOString() })
      .where(eq(userAccountInApp.id, account.id));
    return true;
  });
  if (!confirmed) {
    throw invalidCode();
  }
}
