import "server-only";
import { randomUUID } from "node:crypto";
import bcrypt from "bcryptjs";

/** Same strength as Spring's `new BCryptPasswordEncoder(12)`. */
export const BCRYPT_STRENGTH = 12;

/** BCrypt reads at most 72 bytes of the password. */
export const BCRYPT_MAX_PASSWORD_BYTES = 72;

/**
 * BCrypt hash with the `$2a$` prefix that Spring writes. bcryptjs writes
 * `$2b$`, which differs only for inputs over 255 bytes; both prefixes verify
 * in both APIs.
 *
 * Like Spring's `BCrypt.hashpw`, refuses passwords over 72 UTF-8 bytes instead
 * of silently hashing only their first 72 bytes. Callers check the password
 * policy first (`isAcceptablePassword`, which answers `INVALID_PASSWORD`), so
 * this is a safety net, not a validation.
 */
export async function hashPassword(password: string): Promise<string> {
  if (bcrypt.truncates(password)) {
    throw new RangeError(`A senha a ser cifrada excede ${BCRYPT_MAX_PASSWORD_BYTES} bytes UTF-8.`);
  }
  const hash = await bcrypt.hash(password, BCRYPT_STRENGTH);
  return hash.startsWith("$2b$") ? `$2a$${hash.slice(4)}` : hash;
}

/**
 * Verifies a password against a BCrypt hash; a malformed hash never matches.
 * The candidate may exceed 72 UTF-8 bytes (the request rules count UTF-16
 * units, as Bean Validation does): only its first 72 bytes are compared, as
 * Spring's `BCrypt.checkpw` does, so both APIs give the same answer. Stored
 * hashes never come from more than 72 bytes.
 */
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
