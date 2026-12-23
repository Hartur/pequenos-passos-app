import "server-only";
import { randomUUID } from "node:crypto";
import { and, asc, eq, isNull } from "drizzle-orm";
import { habitGoalHistoryInApp } from "@/server/db/schema";
import type { Executor } from "./account-store";

/**
 * Validity periods of a habit's goal (`habit_goal_history`). A period opens
 * when a habit is created with a goal or its goal or unit changes, and the
 * previous one closes at the same moment.
 */

/** Opens a period starting at `validFrom` (ISO text). */
export async function openGoalPeriod(
  tx: Executor,
  accountId: string,
  habitId: string,
  goal: string,
  unit: string | null,
  validFrom: string,
): Promise<void> {
  await tx.insert(habitGoalHistoryInApp).values({ id: randomUUID(), habitId, accountId, goal, unit, validFrom });
}

/** Closes the open period of the habit, if any, at `validUntil` (ISO text). */
export async function closeCurrentGoalPeriod(
  tx: Executor,
  accountId: string,
  habitId: string,
  validUntil: string,
): Promise<void> {
  await tx
    .update(habitGoalHistoryInApp)
    .set({ validUntil })
    .where(
      and(
        eq(habitGoalHistoryInApp.accountId, accountId),
        eq(habitGoalHistoryInApp.habitId, habitId),
        isNull(habitGoalHistoryInApp.validUntil),
      ),
    );
}

export type GoalPeriod = typeof habitGoalHistoryInApp.$inferSelect;

/** Every period of the account, by habit and start (data export). */
export function goalPeriodsForExport(db: Executor, accountId: string): Promise<GoalPeriod[]> {
  return db
    .select()
    .from(habitGoalHistoryInApp)
    .where(eq(habitGoalHistoryInApp.accountId, accountId))
    .orderBy(asc(habitGoalHistoryInApp.habitId), asc(habitGoalHistoryInApp.validFrom));
}
