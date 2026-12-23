import "server-only";
import { and, asc, eq, isNotNull, lte, sql } from "drizzle-orm";
import type { Database } from "@/server/db/client";
import { habitInApp, userAccountInApp } from "@/server/db/schema";
import { describeErrorForLog } from "@/server/http/route";
import { epochMicrosToIso, type EpochMicros } from "@/server/time/micro-instant";
import type { Executor } from "./account-store";
import { keepOnlyHabit, updateAccountPlan } from "./plan-downgrade";

/**
 * Definitive removal of the habits hidden after premium ended (API
 * specification, section 8), ported from Spring's
 * `SubscriptionService.processDueRemovals`. Logs and goal history go with
 * the habit (`ON DELETE CASCADE`). No removal marker is written: devices
 * already dropped the habit when it was hidden.
 */

/**
 * The habit kept when the choice was never made: the most recent log, then
 * the oldest creation, then the UUID.
 */
async function habitToKeepWhenChoiceExpires(tx: Executor, accountId: string): Promise<string | null> {
  const rows = await tx.execute<{ id: string }>(sql`
    SELECT h.id FROM app.habit h
    LEFT JOIN app.habit_log l ON l.habit_id = h.id AND l.account_id = h.account_id
    WHERE h.account_id = ${accountId} AND h.hidden_at IS NULL AND h.archived_at IS NULL
    GROUP BY h.id, h.created_at
    ORDER BY max(l.record_date) DESC NULLS LAST, h.created_at ASC, h.id ASC
    LIMIT 1`);
  return rows[0]?.id ?? null;
}

async function processDueRemovalsForAccount(tx: Executor, accountId: string, now: EpochMicros): Promise<number> {
  const [account] = await tx
    .select({ pending: userAccountInApp.activeHabitChoicePending })
    .from(userAccountInApp)
    .where(eq(userAccountInApp.id, accountId))
    .limit(1)
    .for("update");
  if (account === undefined) {
    return 0;
  }
  const due = and(eq(habitInApp.accountId, accountId), lte(habitInApp.removalScheduledAt, epochMicrosToIso(now)));
  const [anyDue] = await tx.select({ id: habitInApp.id }).from(habitInApp).where(due).limit(1);
  if (anyDue === undefined) {
    return 0;
  }
  if (account.pending) {
    await keepOnlyHabit(tx, accountId, await habitToKeepWhenChoiceExpires(tx, accountId), now);
    await updateAccountPlan(tx, accountId, now, { activeHabitChoicePending: false });
  }
  const removed = await tx
    .delete(habitInApp)
    .where(and(due, isNotNull(habitInApp.hiddenAt)))
    .returning({ id: habitInApp.id });
  return removed.length;
}

/**
 * Scheduled job: removes the hidden habits whose removal date is at or
 * before `now`. Each account runs in its own transaction; a failure is
 * logged (technical ids only) without stopping the others. Idempotent.
 * Returns how many habits were removed.
 */
export async function processDueRemovals(db: Database, now: EpochMicros): Promise<number> {
  const accounts = await db
    .selectDistinct({ accountId: habitInApp.accountId })
    .from(habitInApp)
    .where(lte(habitInApp.removalScheduledAt, epochMicrosToIso(now)))
    .orderBy(asc(habitInApp.accountId));
  let removed = 0;
  for (const { accountId } of accounts) {
    try {
      removed += await db.transaction((tx) => processDueRemovalsForAccount(tx, accountId, now));
    } catch (error) {
      console.warn(`Falha ao remover os hábitos vencidos da conta ${accountId}: ${describeErrorForLog(error)}`);
    }
  }
  return removed;
}

