import "server-only";
import { createHash, timingSafeEqual } from "node:crypto";

const sha256 = (value: string) => createHash("sha256").update(value, "utf8").digest();

/**
 * Whether the `Authorization` header is `Bearer <CRON_SECRET>`, the header
 * the Vercel cron sends. Both sides are hashed before `timingSafeEqual`, so
 * the comparison takes the same time whatever the received length. Without
 * a configured secret, every call is refused.
 */
export function isAuthorizedCronRequest(authorization: string | null, secret: string | undefined): boolean {
  if (secret === undefined || secret === "" || authorization === null) {
    return false;
  }
  return timingSafeEqual(sha256(authorization), sha256(`Bearer ${secret}`));
}
