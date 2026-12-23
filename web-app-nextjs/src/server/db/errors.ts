const UNIQUE_VIOLATION = "23505";

/** Whether the error (or one it wraps, as Drizzle does) is a PostgreSQL unique or primary key violation. */
export function isUniqueViolation(error: unknown): boolean {
  let current: unknown = error;
  for (let depth = 0; current instanceof Error && depth < 10; depth++) {
    if ((current as Error & { code?: unknown }).code === UNIQUE_VIOLATION) {
      return true;
    }
    current = current.cause;
  }
  return false;
}
