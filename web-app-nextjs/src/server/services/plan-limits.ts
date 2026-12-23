import "server-only";
import type { AccountPlan } from "@/domain/plan/account-plan";
import * as policy from "@/domain/plan/plan-limit-policy";
import { ApiError } from "@/server/http/api-error";

/**
 * Plan limit checks for the use cases, which call them inside the write
 * transaction after `lockAccountForWrite`. A violation answers `409` with the
 * limit code and the `limit` property, as Spring's `PlanLimitService` does.
 */

function limitReached(violation: policy.PlanLimitViolation): ApiError {
  return new ApiError(409, violation.code, `O limite deste plano foi atingido. Limite atual: ${violation.limit}.`, {
    limit: violation.limit,
  });
}

function guard(check: () => void): void {
  try {
    check();
  } catch (error) {
    if (error instanceof policy.PlanLimitViolation) {
      throw limitReached(error);
    }
    throw error;
  }
}

export function requireActiveHabitCapacity(plan: AccountPlan, activeHabitCount: number): void {
  guard(() => policy.requireActiveHabitCapacity(plan, activeHabitCount));
}

export function requireDailyLogCapacity(plan: AccountPlan, existingLogsForHabitAndDate: number): void {
  guard(() => policy.requireDailyLogCapacity(plan, existingLogsForHabitAndDate));
}
