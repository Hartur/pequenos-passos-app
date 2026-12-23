import "server-only";
import { processDueRemovals } from "@/server/services/habit-removal-service";
import { processDueSubscriptions } from "@/server/services/subscription-service";
import { purgeExpiredTombstones } from "@/server/services/tombstone-cleanup-service";
import type { CronTask } from "./cron-route";

/**
 * What each cron route runs, in order. How often each route runs is set only
 * in `vercel.json` (`crons[].schedule`). Every task must be idempotent: the
 * Vercel cron can skip or repeat a call.
 */

/** `/api/cron/subscriptions`: renewal and expiration of premium periods. */
export const SUBSCRIPTION_TASKS: readonly CronTask[] = [
  { name: "subscriptions", run: (db, now) => processDueSubscriptions(db, now) },
];

/**
 * `/api/cron/maintenance`: cleanup jobs. New maintenance jobs (such as the
 * cleanup and recovery of LGPD data exports) are added to this list.
 */
export const MAINTENANCE_TASKS: readonly CronTask[] = [
  { name: "hiddenHabitRemoval", run: (db, now) => processDueRemovals(db, now) },
  { name: "syncTombstoneCleanup", run: (db, now) => purgeExpiredTombstones(db, now) },
];
