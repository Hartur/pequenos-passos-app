import "server-only";
import { and, asc, eq, isNotNull, isNull, sql } from "drizzle-orm";
import { AccountPlan } from "@/domain/plan/account-plan";
import { habitInApp, userAccountInApp } from "@/server/db/schema";
import { epochMicrosToIso, type EpochMicros } from "@/server/time/micro-instant";
import type { Executor } from "./account-store";
import { removalDateMicros } from "./subscription-periods";
import {
  clearTombstone,
  nextChangeSeq,
  recordTombstone,
  resendLogsOfHabit,
  SyncEntityType,
  TombstoneReason,
} from "./sync-sequence";

/**
 * Habit transitions at the end and at the return of premium (API
 * specification, sections 7 and 13), ported from Spring's `SubscriptionService`
 * and `Habit`. Unlike the habit endpoints, these queries include hidden
 * habits. Callers hold the account row lock (`SELECT ... FOR UPDATE`).
 */

export const PLAN_DOWNGRADE = "PLAN_DOWNGRADE";

/** Stable order for the rows of one account, so change numbers are assigned deterministically. */
const byCreation = [asc(habitInApp.createdAt), asc(habitInApp.id)] as const;

const ofHabit = (accountId: string, habitId: string) =>
  and(eq(habitInApp.id, habitId), eq(habitInApp.accountId, accountId));

/** Changes the plan and/or the pending choice of the account row. */
export async function updateAccountPlan(
  tx: Executor,
  accountId: string,
  now: EpochMicros,
  changes: { plan?: AccountPlan; activeHabitChoicePending?: boolean },
): Promise<void> {
  await tx
    .update(userAccountInApp)
    .set({ ...changes, updatedAt: epochMicrosToIso(now) })
    .where(eq(userAccountInApp.id, accountId));
}

/** Account habits that are not hidden (archived included), locked, in creation order. */
export async function lockVisibleHabitsOfAccount(tx: Executor, accountId: string) {
  return tx
    .select({ id: habitInApp.id, archivedAt: habitInApp.archivedAt })
    .from(habitInApp)
    .where(and(eq(habitInApp.accountId, accountId), isNull(habitInApp.hiddenAt)))
    .orderBy(...byCreation)
    .for("update");
}

/**
 * Hides the habit after the end of premium (`hidden_reason = PLAN_DOWNGRADE`),
 * keeping its removal date, and records a `HIDDEN` removal marker so devices
 * drop their copy.
 */
export async function hideHabit(tx: Executor, accountId: string, habitId: string, now: EpochMicros): Promise<void> {
  const changeSeq = await nextChangeSeq(tx, accountId);
  const moment = epochMicrosToIso(now);
  const [row] = await tx
    .update(habitInApp)
    .set({
      hiddenAt: moment,
      hiddenReason: PLAN_DOWNGRADE,
      updatedAt: moment,
      version: sql`${habitInApp.version} + 1`,
      changeSeq,
    })
    .where(ofHabit(accountId, habitId))
    .returning({ version: habitInApp.version });
  if (row === undefined) {
    throw new Error("Habit not found while hiding it");
  }
  await recordTombstone(tx, {
    accountId,
    entityType: SyncEntityType.HABIT,
    entityId: habitId,
    reason: TombstoneReason.HIDDEN,
    version: Number(row.version),
    changeSeq,
  });
}

/** Keeps the habit active on the free plan: not hidden, not archived, no removal date. */
export async function keepHabit(tx: Executor, accountId: string, habitId: string, now: EpochMicros): Promise<void> {
  const changeSeq = await nextChangeSeq(tx, accountId);
  await tx
    .update(habitInApp)
    .set({
      hiddenAt: null,
      hiddenReason: null,
      removalScheduledAt: null,
      archivedAt: null,
      updatedAt: epochMicrosToIso(now),
      version: sql`${habitInApp.version} + 1`,
      changeSeq,
    })
    .where(ofHabit(accountId, habitId));
}

/** Keeps `keepId` and hides every other habit that is not hidden yet; without `keepId`, hides them all. */
export async function keepOnlyHabit(
  tx: Executor,
  accountId: string,
  keepId: string | null,
  now: EpochMicros,
): Promise<void> {
  for (const habit of await lockVisibleHabitsOfAccount(tx, accountId)) {
    if (habit.id === keepId) {
      await keepHabit(tx, accountId, habit.id, now);
    } else {
      await hideHabit(tx, accountId, habit.id, now);
    }
  }
}

/**
 * The change to the free plan when a subscription expires: free plan, removal
 * date (now + 3 months) on every habit that is not hidden, and the pending
 * choice of the habit to keep. Without any active habit there is nothing to
 * choose: the archived habits are hidden right away and no choice is pending.
 * Scheduling the removal does not take a change number; hiding does.
 */
export async function applyDowngrade(tx: Executor, accountId: string, now: EpochMicros): Promise<void> {
  const visible = await lockVisibleHabitsOfAccount(tx, accountId);
  if (visible.length === 0) {
    await updateAccountPlan(tx, accountId, now, { plan: AccountPlan.FREE, activeHabitChoicePending: false });
    return;
  }
  await tx
    .update(habitInApp)
    .set({ removalScheduledAt: epochMicrosToIso(removalDateMicros(now)), updatedAt: epochMicrosToIso(now) })
    .where(and(eq(habitInApp.accountId, accountId), isNull(habitInApp.hiddenAt)));
  const hasActive = visible.some((habit) => habit.archivedAt === null);
  if (!hasActive) {
    for (const habit of visible) {
      await hideHabit(tx, accountId, habit.id, now);
    }
  }
  await updateAccountPlan(tx, accountId, now, { plan: AccountPlan.FREE, activeHabitChoicePending: hasActive });
}

/**
 * Subscribing again before the removal: every habit with a removal date loses
 * it; hidden habits come back archived, lose their `HIDDEN` marker and get a
 * new change number, as do all their logs, so devices receive them again.
 */
export async function restoreScheduledHabits(tx: Executor, accountId: string, now: EpochMicros): Promise<void> {
  const scheduled = await tx
    .select({ id: habitInApp.id, hiddenAt: habitInApp.hiddenAt })
    .from(habitInApp)
    .where(and(eq(habitInApp.accountId, accountId), isNotNull(habitInApp.removalScheduledAt)))
    .orderBy(...byCreation)
    .for("update");
  const moment = epochMicrosToIso(now);
  for (const habit of scheduled) {
    if (habit.hiddenAt === null) {
      await tx.update(habitInApp).set({ removalScheduledAt: null }).where(ofHabit(accountId, habit.id));
      continue;
    }
    const changeSeq = await nextChangeSeq(tx, accountId);
    await tx
      .update(habitInApp)
      .set({
        hiddenAt: null,
        hiddenReason: null,
        removalScheduledAt: null,
        archivedAt: sql`coalesce(${habitInApp.archivedAt}, ${moment}::timestamptz)`,
        updatedAt: moment,
        version: sql`${habitInApp.version} + 1`,
        changeSeq,
      })
      .where(ofHabit(accountId, habit.id));
    await clearTombstone(tx, accountId, SyncEntityType.HABIT, habit.id);
    await resendLogsOfHabit(tx, accountId, habit.id);
  }
}
