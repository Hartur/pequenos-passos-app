import "server-only";
import { getSql } from "@/server/db/client";

const TIMEOUT_MS = 3_000;

/** Whether the database answers `SELECT 1` in time, like Spring's DataSourceHealthIndicator. */
export async function isDatabaseUp(): Promise<boolean> {
  let timer: NodeJS.Timeout | undefined;
  const timeout = new Promise<false>((resolve) => {
    timer = setTimeout(() => resolve(false), TIMEOUT_MS);
  });
  try {
    const check = getSql()`SELECT 1`.then(() => true);
    return await Promise.race([check, timeout]);
  } catch {
    return false;
  } finally {
    clearTimeout(timer);
  }
}
