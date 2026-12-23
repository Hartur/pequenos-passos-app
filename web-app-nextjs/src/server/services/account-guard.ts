import "server-only";
import { eq, sql } from "drizzle-orm";
import { isAccountPlan, type AccountPlan } from "@/domain/plan/account-plan";
import { userAccountInApp } from "@/server/db/schema";
import { ApiError } from "@/server/http/api-error";
import { dbTimestampToMicros, type EpochMicros } from "@/server/time/micro-instant";
import type { Executor } from "./account-store";
import { invalidCredentials } from "./auth-errors";

/** What the habit, log, plan and report use cases read from the account row. */
export interface AccountState {
  plan: AccountPlan;
  timezone: string;
  activeHabitChoicePending: boolean;
}

/** The account row locked for the rest of the transaction, with the database clock read after the lock. */
export interface LockedAccount extends AccountState {
  /** `clock_timestamp()` of this transaction: the "now" of every timestamp it writes. */
  now: EpochMicros;
}

const accountState = {
  plan: userAccountInApp.plan,
  timezone: userAccountInApp.timezone,
  activeHabitChoicePending: userAccountInApp.activeHabitChoicePending,
};

function toState(row: { plan: string; timezone: string; activeHabitChoicePending: boolean }): AccountState {
  if (!isAccountPlan(row.plan)) {
    throw new Error("Unknown account plan");
  }
  return { plan: row.plan, timezone: row.timezone, activeHabitChoicePending: row.activeHabitChoicePending };
}

/**
 * Locks the account row (`SELECT ... FOR UPDATE`) until the transaction ends.
 * Every write on habits and logs takes this lock before reading counts, so
 * plan limits are checked one request at a time per account, as Spring's
 * `PlanLimitService.lockPlanForLimitCheck` does. A missing account answers
 * `INVALID_CREDENTIALS`, like Spring.
 *
 * `now` comes from `clock_timestamp()` with microseconds; if the row was
 * locked by another writer, PostgreSQL evaluates it again after the wait.
 */
export async function lockAccountForWrite(tx: Executor, accountId: string): Promise<LockedAccount> {
  const [row] = await tx
    .select({ ...accountState, now: sql<string>`clock_timestamp()::text` })
    .from(userAccountInApp)
    .where(eq(userAccountInApp.id, accountId))
    .limit(1)
    .for("update");
  if (row === undefined) {
    throw invalidCredentials();
  }
  return { ...toState(row), now: dbTimestampToMicros(row.now) };
}

/** Reads the account without locking it (read-only use cases). */
export async function readAccountState(db: Executor, accountId: string): Promise<AccountState> {
  const [row] = await db.select(accountState).from(userAccountInApp).where(eq(userAccountInApp.id, accountId)).limit(1);
  if (row === undefined) {
    throw invalidCredentials();
  }
  return toState(row);
}

export function activeHabitChoiceRequired(): ApiError {
  return new ApiError(409, "ACTIVE_HABIT_CHOICE_REQUIRED", "Escolha um hábito para continuar usando o plano gratuito.");
}

/**
 * While the account must choose the habit it keeps after the end of premium,
 * habit, log and report operations answer `409 ACTIVE_HABIT_CHOICE_REQUIRED`
 * (API specification, section 7).
 */
export function requireActiveHabitChoiceResolved(account: Pick<AccountState, "activeHabitChoicePending">): void {
  if (account.activeHabitChoicePending) {
    throw activeHabitChoiceRequired();
  }
}
