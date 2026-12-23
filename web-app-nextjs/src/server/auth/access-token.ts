import "server-only";
import { randomUUID } from "node:crypto";
import { jwtVerify, SignJWT } from "jose";
import { z } from "zod";

/**
 * Access tokens with the same shape as Spring's AccessTokenService, so either
 * API accepts the other's tokens when they share SECURITY_JWT_SECRET: HS256,
 * header `typ: JWT`, claims `iss`, `sub` (account id), `iat`, `exp`, `jti`.
 */
export const ACCESS_TOKEN_ISSUER = "pequenos-passos-api";
export const ACCESS_TOKEN_SECONDS = 900;

export interface IssuedAccessToken {
  value: string;
  expiresAt: Date;
}

/** The signing key: the secret is standard Base64, as in Spring (validated by `env.ts`). */
export function accessTokenKey(base64Secret: string): Uint8Array {
  const key = Buffer.from(base64Secret, "base64");
  if (key.length < 32) {
    throw new Error("SECURITY_JWT_SECRET deve conter pelo menos 256 bits.");
  }
  return new Uint8Array(key);
}

export async function issueAccessToken(key: Uint8Array, accountId: string, now: Date = new Date()): Promise<IssuedAccessToken> {
  const issuedAt = Math.floor(now.getTime() / 1000);
  const expiresAt = new Date(now.getTime() + ACCESS_TOKEN_SECONDS * 1000);
  const value = await new SignJWT({})
    .setProtectedHeader({ alg: "HS256", typ: "JWT" })
    .setIssuer(ACCESS_TOKEN_ISSUER)
    .setSubject(accountId)
    .setIssuedAt(issuedAt)
    .setExpirationTime(issuedAt + ACCESS_TOKEN_SECONDS)
    .setJti(randomUUID())
    .sign(key);
  return { value, expiresAt };
}

const accountIdSchema = z.uuid();

/**
 * The account id of a valid token, or `null`. The algorithm is pinned to
 * HS256 (no `none`, no key confusion); `typ`, `iss` and `exp` are required
 * like in Spring, and `sub` must be a UUID.
 */
export async function verifyAccessToken(key: Uint8Array, token: string): Promise<string | null> {
  try {
    const { payload } = await jwtVerify(token, key, {
      algorithms: ["HS256"],
      issuer: ACCESS_TOKEN_ISSUER,
      typ: "JWT",
      requiredClaims: ["exp", "sub"],
    });
    const subject = accountIdSchema.safeParse(payload.sub);
    return subject.success ? subject.data.toLowerCase() : null;
  } catch {
    return null;
  }
}
