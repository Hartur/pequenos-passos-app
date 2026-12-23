import { describe, expect, it } from "vitest";
import { AccountPlan, isAccountPlan, planLimits } from "./account-plan";
import {
  PlanLimitViolation,
  requireActiveHabitCapacity,
  requireDailyLogCapacity,
} from "./plan-limit-policy";

function violationOf(action: () => void): PlanLimitViolation {
  try {
    action();
  } catch (error) {
    if (error instanceof PlanLimitViolation) return error;
    throw error;
  }
  throw new Error("expected a PlanLimitViolation");
}

describe("PlanLimitPolicy", () => {
  it("free plan allows one active habit and rejects the next", () => {
    expect(() => requireActiveHabitCapacity(AccountPlan.FREE, 0)).not.toThrow();

    const violation = violationOf(() => requireActiveHabitCapacity(AccountPlan.FREE, 1));
    expect(violation.code).toBe("PLAN_LIMIT_ACTIVE_HABITS");
    expect(violation.limit).toBe(1);
  });

  it("premium plan allows thirty active habits", () => {
    expect(() => requireActiveHabitCapacity(AccountPlan.PREMIUM, 29)).not.toThrow();

    expect(violationOf(() => requireActiveHabitCapacity(AccountPlan.PREMIUM, 30)).limit).toBe(30);
  });

  it("free and premium plans enforce daily log limits per habit and date", () => {
    expect(() => requireDailyLogCapacity(AccountPlan.FREE, 0)).not.toThrow();
    expect(() => requireDailyLogCapacity(AccountPlan.PREMIUM, 4)).not.toThrow();

    expect(violationOf(() => requireDailyLogCapacity(AccountPlan.FREE, 1)).code).toBe("PLAN_LIMIT_DAILY_LOGS");
    expect(violationOf(() => requireDailyLogCapacity(AccountPlan.PREMIUM, 5)).limit).toBe(5);
  });

  it("counts above the limit, as after a downgrade, are also rejected", () => {
    expect(violationOf(() => requireActiveHabitCapacity(AccountPlan.FREE, 30)).limit).toBe(1);
  });

  it("a count that is not a number never passes", () => {
    expect(() => requireActiveHabitCapacity(AccountPlan.PREMIUM, Number.NaN)).toThrow(PlanLimitViolation);
  });
});

describe("AccountPlan", () => {
  it("uses the wire values of the API", () => {
    expect(Object.values(AccountPlan)).toEqual(["FREE", "PREMIUM"]);
    expect(planLimits(AccountPlan.FREE)).toEqual({ activeHabits: 1, dailyLogsPerHabit: 1 });
    expect(planLimits(AccountPlan.PREMIUM)).toEqual({ activeHabits: 30, dailyLogsPerHabit: 5 });
  });

  it("rejects unknown plans", () => {
    expect(isAccountPlan("free")).toBe(false);
    expect(isAccountPlan("toString")).toBe(false);
    expect(() => planLimits("GOLD" as AccountPlan)).toThrow(TypeError);
  });
});
