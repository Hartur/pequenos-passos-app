import "server-only";
import { epochMicrosToDate } from "@/server/time/micro-instant";
import { cleanupExpiredExports, recoverStaleExports } from "@/server/services/data-export-service";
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
  { name: "subscriptions", run: async (db, now) => ({ processed: await processDueSubscriptions(db, now) }) },
];

/**
 * `/api/cron/maintenance`: cleanup and recovery jobs. New maintenance jobs
 * are added to this list; each runs even if a previous one failed.
 */
export const MAINTENANCE_TASKS: readonly CronTask[] = [
  { name: "hiddenHabitRemoval", run: async (db, now) => ({ removed: await processDueRemovals(db, now) }) },
  { name: "syncTombstoneCleanup", run: async (db, now) => ({ purged: await purgeExpiredTombstones(db, now) }) },
  {
    name: "dataExportRecovery",
    run: async (db, now) => ({ ...(await recoverStaleExports(epochMicrosToDate(now), db)) }),
  },
  {
    name: "dataExportCleanup",
    run: async (db, now) => ({ deleted: await cleanupExpiredExports(epochMicrosToDate(now), db) }),
  },
];
