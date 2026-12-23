/**
 * Optimistic-concurrency rule shared by the write endpoints and the sync
 * protocol. An absent expected version means "no check" (the web client does
 * not send versions).
 */
export function isStale(expectedVersion: number | null | undefined, currentVersion: number): boolean {
  return expectedVersion != null && expectedVersion !== currentVersion;
}
