/** Account plan, with the same values the API and the database use. */
export const AccountPlan = {
  FREE: "FREE",
  PREMIUM: "PREMIUM",
} as const;

export type AccountPlan = (typeof AccountPlan)[keyof typeof AccountPlan];

export const ACCOUNT_PLANS: readonly AccountPlan[] = Object.freeze([AccountPlan.FREE, AccountPlan.PREMIUM]);

export interface PlanLimits {
  readonly activeHabits: number;
  readonly dailyLogsPerHabit: number;
}

const LIMITS: Readonly<Record<AccountPlan, PlanLimits>> = Object.freeze({
  FREE: Object.freeze({ activeHabits: 1, dailyLogsPerHabit: 1 }),
  PREMIUM: Object.freeze({ activeHabits: 30, dailyLogsPerHabit: 5 }),
});

export function isAccountPlan(value: unknown): value is AccountPlan {
  return value === AccountPlan.FREE || value === AccountPlan.PREMIUM;
}

/** Limits of the plan, as described in docs/produto/planos-e-limites.md. */
export function planLimits(plan: AccountPlan): PlanLimits {
  if (!isAccountPlan(plan)) throw new TypeError("Plano desconhecido.");
  return LIMITS[plan];
}
