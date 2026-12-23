import "server-only";
import { randomUUID } from "node:crypto";
import { eq } from "drizzle-orm";
import { timezoneForRegistration } from "@/domain/account/account-profile-policy";
import { isAcceptablePassword } from "@/domain/account/password-policy";
import { CURRENT_TERMS_VERSION, isCurrentTermsVersion } from "@/domain/account/terms-of-use";
import { issueAccessToken } from "@/server/auth/access-token";
import { hashPassword, verifyAgainstDummyHash, verifyPassword } from "@/server/auth/password-hasher";
import { hashRefreshToken, newRefreshToken, refreshTokenExpiry } from "@/server/auth/refresh-token";
import { refreshTokenInApp, userAccountInApp } from "@/server/db/schema";
import { ApiError } from "@/server/http/api-error";
import { parseDbTimestamp } from "@/server/http/instant";
import { findAccountByEmail, findAccountById, normalizeEmail, revokeAllRefreshTokens, type Executor } from "./account-store";
import type { AuthDependencies } from "./auth-dependencies";
import { invalidCredentials, invalidPassword, withProfileErrors } from "./auth-errors";
import { issueConfirmation } from "./email-confirmation-service";

export interface SessionTokens {
  accessToken: string;
  accessTokenExpiresAt: Date;
  refreshToken: string;
}

export interface Registration {
  email: string;
  password: string;
  displayName: string | null;
  timezone: string | null;
  acceptedTermsVersion: string | null;
}

const UNIQUE_VIOLATION = "23505";

function emailAlreadyRegistered(): ApiError {
  return new ApiError(409, "ACCOUNT_EMAIL_ALREADY_REGISTERED", "Já existe uma conta com este e-mail.");
}

/**
 * Creates an unconfirmed account that accepted the current terms and e-mails
 * a confirmation code after the commit. Error order as in Spring: terms,
 * password, existing e-mail, time zone.
 */
export async function registerPending(deps: AuthDependencies, registration: Registration): Promise<void> {
  if (!isCurrentTermsVersion(registration.acceptedTermsVersion)) {
    throw new ApiError(400, "TERMS_NOT_ACCEPTED", "Aceite os Termos de Uso e a Política de Privacidade para criar a conta.");
  }
  const email = normalizeEmail(registration.email);
  if (!isAcceptablePassword(registration.password)) {
    throw invalidPassword();
  }
  if ((await findAccountByEmail(deps.db, email)) !== undefined) {
    throw emailAlreadyRegistered();
  }
  const timezone = withProfileErrors(() => timezoneForRegistration(registration.timezone));
  const passwordHash = await hashPassword(registration.password);
  const now = new Date();
  const nowText = now.toISOString();
  const account = { id: randomUUID(), email };

  let mail;
  try {
    mail = await deps.db.transaction(async (tx) => {
      await tx.insert(userAccountInApp).values({
        id: account.id,
        email,
        passwordHash,
        displayName: registration.displayName,
        timezone,
        emailConfirmed: false,
        plan: "FREE",
        termsVersion: CURRENT_TERMS_VERSION,
        termsAcceptedAt: nowText,
        createdAt: nowText,
        updatedAt: nowText,
      });
      return issueConfirmation(tx, account, deps.webBaseUrl, now);
    });
  } catch (error) {
    // A concurrent registration of the same e-mail lost the race on the unique index.
    if (isUniqueViolation(error)) {
      throw emailAlreadyRegistered();
    }
    throw error;
  }
  deps.sendAfterResponse([mail]);
}

/**
 * Opens a session. An e-mail without account still costs one hash check, so
 * the response time does not reveal accounts; a wrong password is answered
 * before an unconfirmed e-mail.
 */
export async function login(deps: AuthDependencies, email: string, password: string): Promise<SessionTokens> {
  const account = await findAccountByEmail(deps.db, normalizeEmail(email));
  if (account === undefined) {
    await verifyAgainstDummyHash(password);
    throw invalidCredentials();
  }
  if (!(await verifyPassword(password, account.passwordHash))) {
    throw invalidCredentials();
  }
  if (!account.emailConfirmed) {
    throw new ApiError(403, "EMAIL_NOT_CONFIRMED", "Confirme seu e-mail antes de entrar.");
  }
  return issueSession(deps, deps.db, account.id);
}

/** Rotates a refresh token: the presented one is revoked and a new session is issued, atomically. */
export async function refresh(deps: AuthDependencies, refreshToken: string | null | undefined): Promise<SessionTokens> {
  if (refreshToken == null || refreshToken.trim() === "") {
    throw invalidCredentials();
  }
  const hash = hashRefreshToken(refreshToken);
  const session = await deps.db.transaction(async (tx) => {
    const [stored] = await tx
      .select()
      .from(refreshTokenInApp)
      .where(eq(refreshTokenInApp.tokenHash, hash))
      .limit(1)
      .for("update");
    const now = new Date();
    if (stored === undefined || stored.revokedAt !== null || parseDbTimestamp(stored.expiresAt).getTime() <= now.getTime()) {
      return null;
    }
    await tx.update(refreshTokenInApp).set({ revokedAt: now.toISOString() }).where(eq(refreshTokenInApp.id, stored.id));
    return issueSession(deps, tx, stored.accountId);
  });
  if (session === null) {
    throw invalidCredentials();
  }
  return session;
}

/** Revokes the refresh token, if it exists; never fails for unknown tokens. */
export async function logout(deps: AuthDependencies, refreshToken: string | null | undefined): Promise<void> {
  if (refreshToken == null || refreshToken.trim() === "") {
    return;
  }
  const hash = hashRefreshToken(refreshToken);
  await deps.db.transaction(async (tx) => {
    const [stored] = await tx
      .select()
      .from(refreshTokenInApp)
      .where(eq(refreshTokenInApp.tokenHash, hash))
      .limit(1)
      .for("update");
    if (stored !== undefined && stored.revokedAt === null) {
      await tx.update(refreshTokenInApp).set({ revokedAt: new Date().toISOString() }).where(eq(refreshTokenInApp.id, stored.id));
    }
  });
}

/** Changes the password after checking the current one, and revokes every session of the account. */
export async function changePassword(
  deps: AuthDependencies,
  accountId: string,
  currentPassword: string,
  newPassword: string,
): Promise<void> {
  const account = await findAccountById(deps.db, accountId);
  if (account === undefined) {
    throw invalidCredentials();
  }
  if (!isAcceptablePassword(newPassword)) {
    throw invalidPassword();
  }
  if (!(await verifyPassword(currentPassword, account.passwordHash))) {
    throw invalidCredentials();
  }
  const passwordHash = await hashPassword(newPassword);
  const now = new Date();
  await deps.db.transaction(async (tx) => {
    await tx
      .update(userAccountInApp)
      .set({ passwordHash, updatedAt: now.toISOString() })
      .where(eq(userAccountInApp.id, accountId));
    await revokeAllRefreshTokens(tx, accountId, now);
  });
}

async function issueSession(deps: AuthDependencies, db: Executor, accountId: string): Promise<SessionTokens> {
  const accessToken = await issueAccessToken(deps.accessTokenKey, accountId);
  const refreshToken = newRefreshToken();
  const now = new Date();
  await db.insert(refreshTokenInApp).values({
    id: randomUUID(),
    accountId,
    tokenHash: hashRefreshToken(refreshToken),
    expiresAt: refreshTokenExpiry(now).toISOString(),
    createdAt: now.toISOString(),
  });
  return { accessToken: accessToken.value, accessTokenExpiresAt: accessToken.expiresAt, refreshToken };
}

function isUniqueViolation(error: unknown): boolean {
  for (let current: unknown = error; current instanceof Error; current = current.cause) {
    if ((current as { code?: unknown }).code === UNIQUE_VIOLATION) {
      return true;
    }
  }
  return false;
}
