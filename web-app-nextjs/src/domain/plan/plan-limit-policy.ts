import { planLimits, type AccountPlan } from "./account-plan";

/** Problem Details `code` values the API returns when a plan limit is reached. */
export const PlanLimitCode = {
  ACTIVE_HABITS: "PLAN_LIMIT_ACTIVE_HABITS",
  DAILY_LOGS: "PLAN_LIMIT_DAILY_LOGS",
} as const;

export type PlanLimitCode = (typeof PlanLimitCode)[keyof typeof PlanLimitCode];

/** Thrown when an action would exceed a plan limit; the service turns it into a 409. */
export class PlanLimitViolation extends Error {
  constructor(
    readonly code: PlanLimitCode,
    readonly limit: number,
  ) {
    super(code);
    this.name = "PlanLimitViolation";
  }
}

export function requireActiveHabitCapacity(plan: AccountPlan, activeHabitCount: number): void {
  const limit = planLimits(plan).activeHabits;
  if (!(activeHabitCount < limit)) throw new PlanLimitViolation(PlanLimitCode.ACTIVE_HABITS, limit);
}

export function requireDailyLogCapacity(plan: AccountPlan, existingLogsForHabitAndDate: number): void {
  const limit = planLimits(plan).dailyLogsPerHabit;
  if (!(existingLogsForHabitAndDate < limit)) throw new PlanLimitViolation(PlanLimitCode.DAILY_LOGS, limit);
}
