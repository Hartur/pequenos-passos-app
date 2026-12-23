import "server-only";
import { randomUUID } from "node:crypto";
import bcrypt from "bcryptjs";

/** Same strength as Spring's `new BCryptPasswordEncoder(12)`. */
export const BCRYPT_STRENGTH = 12;

/**
 * BCrypt hash with the `$2a$` prefix that Spring writes. bcryptjs writes
 * `$2b$`, which differs only for inputs over 255 bytes; passwords here have at
 * most 72 bytes, and both prefixes verify in both APIs.
 */
export async function hashPassword(password: string): Promise<string> {
  const hash = await bcrypt.hash(password, BCRYPT_STRENGTH);
  return hash.startsWith("$2b$") ? `$2a$${hash.slice(4)}` : hash;
}

/** Verifies a password against a BCrypt hash; a malformed hash never matches. */
export async function verifyPassword(password: string, hash: string): Promise<boolean> {
  try {
    return await bcrypt.compare(password, hash);
  } catch {
    return false;
  }
}

let dummyHash: Promise<string> | undefined;

/**
 * Checks the password against a hash of a random value, so a login for an
 * e-mail without account costs one hash check, like a real one. The result is
 * always false.
 */
export async function verifyAgainstDummyHash(password: string): Promise<false> {
  dummyHash ??= hashPassword(randomUUID());
  await verifyPassword(password, await dummyHash);
  return false;
}
