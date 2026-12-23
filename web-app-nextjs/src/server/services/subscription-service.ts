import "server-only";
import { randomUUID } from "node:crypto";
import { and, asc, count, desc, eq, inArray, isNotNull, lte, min } from "drizzle-orm";
import { AccountPlan } from "@/domain/plan/account-plan";
import { SubscriptionStatus } from "@/domain/subscription/subscription-status";
import type { Database } from "@/server/db/client";
import { habitInApp, subscriptionInApp, userAccountInApp } from "@/server/db/schema";
import { getServerEnv } from "@/server/env";
import { ApiError } from "@/server/http/api-error";
import { toInstantJson } from "@/server/http/instant";
import { describeErrorForLog } from "@/server/http/route";
import type { PaymentGateway } from "@/server/payment/payment-gateway";
import { getPaymentGateway } from "@/server/payment/simulated-payment-gateway";
import { dbTimestampToMicros, epochMicrosToIso, type EpochMicros } from "@/server/time/micro-instant";
import { lockAccountForWrite } from "./account-guard";
import type { Executor } from "./account-store";
import { applyDowngrade, restoreScheduledHabits, updateAccountPlan } from "./plan-downgrade";
import { endOfPeriodMicros, renewalStartMicros } from "./subscription-periods";

/**
 * Premium subscription with the simulated payment (API specification,
 * section 7), ported from Spring's `SubscriptionService`. Every write locks
 * the account row first, then the subscription, in the same order as the
 * scheduled expiration, so the two never deadlock.
 */

export const PAYMENT_NOTICE = "O pagamento é simulado. Nenhuma cobrança é feita.";

export interface SubscriptionDependencies {
  gateway: PaymentGateway;
  /** Length of a premium period, in milliseconds. */
  periodMillis: number;
}

export function subscriptionDependencies(): SubscriptionDependencies {
  return { gateway: getPaymentGateway(), periodMillis: getServerEnv().SUBSCRIPTION_PERIOD };
}

/** Body of the `/me/subscription` endpoints, field for field as Spring's `SubscriptionResponse`. */
export interface SubscriptionResponse {
  id: string | null;
  status: SubscriptionStatus | null;
  provider: string | null;
  periodStartAt: string | null;
  periodEndAt: string | null;
  cancelAtPeriodEnd: boolean | null;
  paymentSimulated: boolean;
  hiddenHabitCount: number;
  /** Earliest removal date of the hidden habits. */
  removalAt: string | null;
  paymentNotice: string;
}

type SubscriptionRow = typeof subscriptionInApp.$inferSelect;

function subscriptionConflict(code: string, detail: string): ApiError {
  return new ApiError(409, code, detail);
}

async function latestSubscription(db: Executor, accountId: string): Promise<SubscriptionRow | undefined> {
  const [row] = await db
    .select()
    .from(subscriptionInApp)
    .where(eq(subscriptionInApp.accountId, accountId))
    .orderBy(desc(subscriptionInApp.createdAt), desc(subscriptionInApp.id))
    .limit(1);
  return row;
}

async function requireCurrent(db: Executor, accountId: string): Promise<SubscriptionRow> {
  const current = await latestSubscription(db, accountId);
  if (current === undefined) {
    throw subscriptionConflict("SUBSCRIPTION_NOT_FOUND", "Nenhuma assinatura foi encontrada.");
  }
  return current;
}

async function toResponse(db: Executor, accountId: string, subscription: SubscriptionRow | undefined): Promise<SubscriptionResponse> {
  const [hidden] = await db
    .select({ total: count(), removalAt: min(habitInApp.removalScheduledAt) })
    .from(habitInApp)
    .where(and(eq(habitInApp.accountId, accountId), isNotNull(habitInApp.hiddenAt)));
  const common = {
    paymentSimulated: true,
    hiddenHabitCount: Number(hidden?.total ?? 0),
    removalAt: hidden?.removalAt == null ? null : toInstantJson(hidden.removalAt),
    paymentNotice: PAYMENT_NOTICE,
  };
  if (subscription === undefined) {
    return {
      id: null,
      status: null,
      provider: null,
      periodStartAt: null,
      periodEndAt: null,
      cancelAtPeriodEnd: null,
      ...common,
    };
  }
  return {
    id: subscription.id,
    status: subscription.status as SubscriptionStatus,
    provider: subscription.provider,
    periodStartAt: toInstantJson(subscription.periodStartAt),
    periodEndAt: toInstantJson(subscription.periodEndAt),
    cancelAtPeriodEnd: subscription.cancelAtPeriodEnd,
    ...common,
  };
}

async function updateSubscription(
  tx: Executor,
  id: string,
  changes: Partial<Pick<SubscriptionRow, "status" | "cancelAtPeriodEnd" | "periodStartAt" | "periodEndAt">>,
  now: EpochMicros,
): Promise<SubscriptionRow> {
  const [row] = await tx
    .update(subscriptionInApp)
    .set({ ...changes, updatedAt: epochMicrosToIso(now) })
    .where(eq(subscriptionInApp.id, id))
    .returning();
  return row;
}

const periodEnded = (subscription: SubscriptionRow, now: EpochMicros) =>
  dbTimestampToMicros(subscription.periodEndAt) <= now;

/** The latest subscription, or the empty response; read-only, like Spring. */
export async function getSubscription(db: Database, accountId: string): Promise<SubscriptionResponse> {
  return toResponse(db, accountId, await latestSubscription(db, accountId));
}

/**
 * Subscribes to premium. A current period still running is kept (and a
 * cancellation undone) without charging again; otherwise the gateway charges
 * a new period. Either way, habits scheduled for removal are restored.
 */
export async function subscribe(
  db: Database,
  accountId: string,
  deps: SubscriptionDependencies = subscriptionDependencies(),
): Promise<SubscriptionResponse> {
  return db.transaction(async (tx) => {
    const { now } = await lockAccountForWrite(tx, accountId);
    let current = await latestSubscription(tx, accountId);
    if (current !== undefined && current.status !== SubscriptionStatus.EXPIRED && periodEnded(current, now)) {
      await processDueSubscriptionLocked(tx, accountId, current.id, now, deps);
      current = await latestSubscription(tx, accountId);
    }
    if (current !== undefined && current.status !== SubscriptionStatus.EXPIRED && !periodEnded(current, now)) {
      if (current.status === SubscriptionStatus.CANCELED) {
        current = await updateSubscription(tx, current.id, { status: SubscriptionStatus.ACTIVE, cancelAtPeriodEnd: false }, now);
      }
      await updateAccountPlan(tx, accountId, now, { plan: AccountPlan.PREMIUM });
      await restoreScheduledHabits(tx, accountId, now);
      return toResponse(tx, accountId, current);
    }

    const approval = await deps.gateway.approvePremiumSubscription(accountId);
    if (!approval.approved) {
      throw new ApiError(402, "PREMIUM_PAYMENT_NOT_APPROVED", "Não foi possível aprovar a assinatura premium.");
    }
    await updateAccountPlan(tx, accountId, now, { plan: AccountPlan.PREMIUM, activeHabitChoicePending: false });
    await restoreScheduledHabits(tx, accountId, now);
    const moment = epochMicrosToIso(now);
    const [created] = await tx
      .insert(subscriptionInApp)
      .values({
        id: randomUUID(),
        accountId,
        status: SubscriptionStatus.ACTIVE,
        provider: approval.provider,
        periodStartAt: moment,
        periodEndAt: epochMicrosToIso(endOfPeriodMicros(now, deps.periodMillis)),
        cancelAtPeriodEnd: false,
        createdAt: moment,
        updatedAt: moment,
      })
      .returning();
    return toResponse(tx, accountId, created);
  });
}

/** Cancels at the end of the current period; repeating it is harmless. */
export async function cancelSubscription(db: Database, accountId: string): Promise<SubscriptionResponse> {
  return db.transaction(async (tx) => {
    const account = await lockAccountForWrite(tx, accountId);
    const current = await requireCurrent(tx, accountId);
    if (periodEnded(current, account.now)) {
      throw subscriptionConflict("SUBSCRIPTION_PERIOD_ENDED", "O período da assinatura já terminou.");
    }
    if (current.status === SubscriptionStatus.CANCELED) {
      return toResponse(tx, accountId, current);
    }
    if (current.status !== SubscriptionStatus.ACTIVE || account.plan !== AccountPlan.PREMIUM) {
      throw subscriptionConflict("SUBSCRIPTION_NOT_ACTIVE", "Não há uma assinatura premium ativa para cancelar.");
    }
    const canceled = await updateSubscription(
      tx,
      current.id,
      { status: SubscriptionStatus.CANCELED, cancelAtPeriodEnd: true },
      account.now,
    );
    return toResponse(tx, accountId, canceled);
  });
}

/** Undoes the cancellation before the period ends. */
export async function resumeSubscription(db: Database, accountId: string): Promise<SubscriptionResponse> {
  return db.transaction(async (tx) => {
    const account = await lockAccountForWrite(tx, accountId);
    const current = await requireCurrent(tx, accountId);
    if (
      current.status !== SubscriptionStatus.CANCELED ||
      periodEnded(current, account.now) ||
      account.plan !== AccountPlan.PREMIUM
    ) {
      throw subscriptionConflict("SUBSCRIPTION_NOT_RESUMABLE", "A assinatura não pode ser retomada neste momento.");
    }
    const resumed = await updateSubscription(
      tx,
      current.id,
      { status: SubscriptionStatus.ACTIVE, cancelAtPeriodEnd: false },
      account.now,
    );
    return toResponse(tx, accountId, resumed);
  });
}

/**
 * Processes one due subscription: renews it when active and not canceled
 * (simulated charge) or expires it and moves the account to the free plan.
 * Locks the account, then the subscription, and decides on the locked row,
 * so a concurrent cancellation is never overwritten. Returns whether
 * anything changed.
 */
async function processDueSubscriptionLocked(
  tx: Executor,
  accountId: string,
  subscriptionId: string,
  now: EpochMicros,
  deps: SubscriptionDependencies,
): Promise<boolean> {
  const [account] = await tx
    .select({ id: userAccountInApp.id })
    .from(userAccountInApp)
    .where(eq(userAccountInApp.id, accountId))
    .limit(1)
    .for("update");
  if (account === undefined) {
    return false;
  }
  const [subscription] = await tx
    .select()
    .from(subscriptionInApp)
    .where(and(eq(subscriptionInApp.id, subscriptionId), eq(subscriptionInApp.accountId, accountId)))
    .limit(1)
    .for("update");
  if (subscription === undefined || subscription.status === SubscriptionStatus.EXPIRED || !periodEnded(subscription, now)) {
    return false;
  }
  if (subscription.status === SubscriptionStatus.ACTIVE && !subscription.cancelAtPeriodEnd) {
    const approval = await deps.gateway.approvePremiumSubscription(accountId);
    if (approval.approved) {
      const start = renewalStartMicros(dbTimestampToMicros(subscription.periodEndAt), now, deps.periodMillis);
      await updateSubscription(
        tx,
        subscription.id,
        {
          periodStartAt: epochMicrosToIso(start),
          periodEndAt: epochMicrosToIso(endOfPeriodMicros(start, deps.periodMillis)),
        },
        now,
      );
      return true;
    }
  }
  await updateSubscription(tx, subscription.id, { status: SubscriptionStatus.EXPIRED, cancelAtPeriodEnd: false }, now);
  await applyDowngrade(tx, accountId, now);
  return true;
}

/**
 * Scheduled job: renews or expires every subscription whose period ended by
 * `now`, oldest end first. Each one runs in its own transaction; a failure
 * is logged (technical ids only) and rolled back without stopping the others,
 * which are retried on the next run. Returns how many changed.
 */
export async function processDueSubscriptions(
  db: Database,
  now: EpochMicros,
  deps: SubscriptionDependencies = subscriptionDependencies(),
): Promise<number> {
  const due = await db
    .select({ id: subscriptionInApp.id, accountId: subscriptionInApp.accountId })
    .from(subscriptionInApp)
    .where(
      and(
        inArray(subscriptionInApp.status, [SubscriptionStatus.ACTIVE, SubscriptionStatus.CANCELED]),
        lte(subscriptionInApp.periodEndAt, epochMicrosToIso(now)),
      ),
    )
    .orderBy(asc(subscriptionInApp.periodEndAt), asc(subscriptionInApp.id));
  let processed = 0;
  for (const item of due) {
    try {
      if (await db.transaction((tx) => processDueSubscriptionLocked(tx, item.accountId, item.id, now, deps))) {
        processed++;
      }
    } catch (error) {
      console.warn(`Falha ao processar o fim de período da assinatura ${item.id}: ${describeErrorForLog(error)}`);
    }
  }
  return processed;
}
