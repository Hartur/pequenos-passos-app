import "server-only";
import { and, asc, count, eq, isNull } from "drizzle-orm";
import { planLimits, type AccountPlan, type PlanLimits } from "@/domain/plan/account-plan";
import type { LocalDate } from "@/domain/time/local-date";
import { localDateAt, parseZoneId, UTC } from "@/domain/time/zone-id";
import type { Database } from "@/server/db/client";
import { habitInApp, habitLogInApp } from "@/server/db/schema";
import { readAccountState } from "./account-guard";
import { countActiveHabits } from "./habit-service";

/** Body of `GET /me/plan`, as Spring's `PlanResponse`. */
export interface PlanResponse {
  plan: AccountPlan;
  limits: PlanLimits;
  usage: {
    /** Active habits (not archived, not hidden); comparable to `limits.activeHabits`. */
    activeHabits: number;
    /** Today's logs, in the account's zone, of every habit that is not hidden (archived included). */
    dailyLogs: number;
    /** Today's logs per habit with at least one; each count is comparable to `limits.dailyLogsPerHabit`. */
    dailyLogsByHabit: { habitId: string; count: number }[];
  };
}

/**
 * The account's plan, its limits and today's usage. Not blocked by the
 * pending active-habit choice: the choice screen uses it.
 */
export async function getPlanUsage(db: Database, accountId: string, now: Date = new Date()): Promise<PlanResponse> {
  const account = await readAccountState(db, accountId);
  const today: LocalDate = localDateAt(now, parseZoneId(account.timezone) ?? UTC);
  const activeHabits = await countActiveHabits(db, accountId);
  const byHabit = await db
    .select({ habitId: habitInApp.id, count: count(habitLogInApp.id) })
    .from(habitLogInApp)
    .innerJoin(habitInApp, and(eq(habitInApp.id, habitLogInApp.habitId), eq(habitInApp.accountId, habitLogInApp.accountId)))
    .where(and(eq(habitLogInApp.accountId, accountId), eq(habitLogInApp.recordDate, today), isNull(habitInApp.hiddenAt)))
    .groupBy(habitInApp.id, habitInApp.archivedAt, habitInApp.createdAt)
    .orderBy(asc(habitInApp.archivedAt), asc(habitInApp.createdAt));
  const dailyLogsByHabit = byHabit.map((row) => ({ habitId: row.habitId, count: Number(row.count) }));
  return {
    plan: account.plan,
    limits: { ...planLimits(account.plan) },
    usage: {
      activeHabits,
      dailyLogs: dailyLogsByHabit.reduce((total, entry) => total + entry.count, 0),
      dailyLogsByHabit,
    },
  };
}
