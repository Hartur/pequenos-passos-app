import { describe, expect, it, vi } from "vitest";
import { getDb } from "@/server/db/client";
import type { PaymentGateway } from "@/server/payment/payment-gateway";
import { SimulatedPaymentGateway } from "@/server/payment/simulated-payment-gateway";
import { processDueSubscriptions } from "@/server/services/subscription-service";
import { epochMicrosToJson } from "@/server/time/micro-instant";
import { removalDateMicros } from "@/server/services/subscription-periods";
import { call, setupApiTestDatabase } from "../support/api";
import { accountSeq, archive, createAccount, createHabit, habitCall, habits, tombstone } from "../habits/support";
import {
  accountRow,
  DAY,
  getChoice,
  getSubscription,
  habitRow,
  postCancel,
  postResume,
  postSubscribe,
  rowCount,
  SECOND,
  subscribe,
  subscription,
  subscriptionRow,
} from "./support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();
const PERIOD_30_DAYS = 30 * 86_400_000;
const simulated = { gateway: new SimulatedPaymentGateway(), periodMillis: PERIOD_30_DAYS };

describe("/me/subscription", () => {
  it("answers the empty subscription with the simulated payment notice, and 401 without a token", async () => {
    const account = await createAccount(harness.database);

    const response = await getSubscription(account);

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({
      id: null,
      status: null,
      provider: null,
      periodStartAt: null,
      periodEndAt: null,
      cancelAtPeriodEnd: null,
      paymentSimulated: true,
      hiddenHabitCount: 0,
      removalAt: null,
      paymentNotice: "O pagamento é simulado. Nenhuma cobrança é feita.",
    });
    expect((await call(subscription.GET, "GET", "/api/v1/me/subscription")).status).toBe(401);
    expect((await call(subscription.POST, "POST", "/api/v1/me/subscription")).status).toBe(401);
  });

  it("subscribes with the simulated provider; cancel can be resumed without another subscription", async () => {
    const account = await createAccount(harness.database);

    const started = await postSubscribe(account);
    const startedBody = await started.json();
    expect(started.status).toBe(200);
    expect(startedBody).toMatchObject({
      status: "ACTIVE",
      provider: "simulated",
      cancelAtPeriodEnd: false,
      paymentSimulated: true,
      hiddenHabitCount: 0,
      removalAt: null,
    });
    expect(startedBody.paymentNotice).toContain("Nenhuma cobrança");
    const row = await subscriptionRow(harness.database, startedBody.id);
    expect(row.periodEndAt - row.periodStartAt).toBe(BigInt(30) * DAY);
    expect(startedBody.periodStartAt).toBe(epochMicrosToJson(row.periodStartAt));
    expect((await accountRow(harness.database, account.id)).plan).toBe("PREMIUM");

    const canceled = await postCancel(account);
    expect(canceled.status).toBe(200);
    expect(await canceled.json()).toMatchObject({ id: startedBody.id, status: "CANCELED", cancelAtPeriodEnd: true });
    expect((await (await postCancel(account)).json()).status).toBe("CANCELED");

    const resumed = await postResume(account);
    expect(resumed.status).toBe(200);
    expect(await resumed.json()).toMatchObject({ id: startedBody.id, status: "ACTIVE", cancelAtPeriodEnd: false });

    const notResumable = await postResume(account);
    expect(notResumable.status).toBe(409);
    expect((await notResumable.json()).code).toBe("SUBSCRIPTION_NOT_RESUMABLE");
    expect(await rowCount(harness.database, "subscription", account.id)).toBe(1);
    expect((await accountRow(harness.database, account.id)).plan).toBe("PREMIUM");
  });

  it("subscribing again during a canceled period resumes it without charging again", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    await postCancel(account);

    const again = await (await postSubscribe(account)).json();

    expect(again).toMatchObject({ id, status: "ACTIVE", cancelAtPeriodEnd: false });
    expect(await rowCount(harness.database, "subscription", account.id)).toBe(1);
  });

  it("answers the Spring codes when there is nothing to cancel or resume", async () => {
    const account = await createAccount(harness.database);
    for (const response of [await postCancel(account), await postResume(account)]) {
      expect(response.status).toBe(409);
      expect((await response.json()).code).toBe("SUBSCRIPTION_NOT_FOUND");
    }
    const id = await subscribe(account);
    await harness.database.client`
      UPDATE app.subscription SET period_start_at = now() - interval '31 days', period_end_at = now() - interval '1 day'
      WHERE id = ${id}`;
    const ended = await postCancel(account);
    expect(ended.status).toBe(409);
    expect((await ended.json()).code).toBe("SUBSCRIPTION_PERIOD_ENDED");
  });

  it("answers 405 with Allow for unsupported methods", async () => {
    const account = await createAccount(harness.database);
    const response = await call(subscription.DELETE, "DELETE", "/api/v1/me/subscription", { token: account.token });
    expect(response.status).toBe(405);
    expect(response.headers.get("allow")).toBe("GET, POST");
  });
});

describe("processDueSubscriptions", () => {
  it("renews an active subscription continuing from the previous period end", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    const oldEnd = (await subscriptionRow(harness.database, id)).periodEndAt;

    expect(await processDueSubscriptions(getDb(), oldEnd + BigInt(40) * BigInt(60) * SECOND, simulated)).toBe(1);

    const renewed = await subscriptionRow(harness.database, id);
    expect(renewed.status).toBe("ACTIVE");
    expect(renewed.periodStartAt).toBe(oldEnd);
    expect(renewed.periodEndAt).toBe(oldEnd + BigInt(30) * DAY);
    expect((await accountRow(harness.database, account.id)).plan).toBe("PREMIUM");
    expect(await processDueSubscriptions(getDb(), oldEnd + BigInt(40) * BigInt(60) * SECOND, simulated)).toBe(0);
  });

  it("after a long downtime, renews to the period that contains now", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    const oldEnd = (await subscriptionRow(harness.database, id)).periodEndAt;

    await processDueSubscriptions(getDb(), oldEnd + BigInt(65) * DAY, simulated);

    const renewed = await subscriptionRow(harness.database, id);
    expect(renewed.periodStartAt).toBe(oldEnd + BigInt(60) * DAY);
    expect(renewed.periodEndAt).toBe(oldEnd + BigInt(90) * DAY);
  });

  it("decides on the locked row: a cancellation committed meanwhile expires instead of renewing", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    const oldEnd = (await subscriptionRow(harness.database, id)).periodEndAt;
    await harness.database.client`
      UPDATE app.subscription SET status = 'CANCELED', cancel_at_period_end = true WHERE id = ${id}`;

    await processDueSubscriptions(getDb(), oldEnd + SECOND, simulated);

    const processed = await subscriptionRow(harness.database, id);
    expect(processed.status).toBe("EXPIRED");
    expect(processed.periodEndAt).toBe(oldEnd);
    expect((await accountRow(harness.database, account.id)).plan).toBe("FREE");
  });

  it("rolls back a failing subscription without blocking the others", async () => {
    const failing = await createAccount(harness.database);
    const healthy = await createAccount(harness.database);
    const failingId = await subscribe(failing);
    const healthyId = await subscribe(healthy);
    const failingEnd = (await subscriptionRow(harness.database, failingId)).periodEndAt;
    const healthyEnd = (await subscriptionRow(harness.database, healthyId)).periodEndAt;
    const gateway: PaymentGateway = {
      async approvePremiumSubscription(accountId) {
        if (accountId === failing.id) throw new Error("provedor indisponível");
        return { approved: true, provider: "simulated" };
      },
    };
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {});

    const processed = await processDueSubscriptions(getDb(), healthyEnd + SECOND, { gateway, periodMillis: PERIOD_30_DAYS });

    expect(processed).toBe(1);
    expect(warn).toHaveBeenCalledWith(expect.stringContaining(failingId));
    warn.mockRestore();
    expect((await subscriptionRow(harness.database, healthyId)).periodStartAt).toBe(healthyEnd);
    const untouched = await subscriptionRow(harness.database, failingId);
    expect(untouched).toMatchObject({ status: "ACTIVE", periodEndAt: failingEnd });
    expect((await accountRow(harness.database, failing.id)).plan).toBe("PREMIUM");
  });

  it("expires a declined renewal like a canceled one", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    const end = (await subscriptionRow(harness.database, id)).periodEndAt;
    const declined: PaymentGateway = { approvePremiumSubscription: async () => ({ approved: false, provider: "simulated" }) };

    await processDueSubscriptions(getDb(), end + SECOND, { gateway: declined, periodMillis: PERIOD_30_DAYS });

    expect((await subscriptionRow(harness.database, id)).status).toBe("EXPIRED");
    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "FREE", pending: false });
  });

  it("a premium account without habits expires to free without a pending choice", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    await postCancel(account);

    await processDueSubscriptions(getDb(), (await subscriptionRow(harness.database, id)).periodEndAt + SECOND, simulated);

    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "FREE", pending: false });
    expect((await (await getSubscription(account)).json()).status).toBe("EXPIRED");
  });

  it("with only archived habits, hides them with markers and does not get stuck on an empty choice", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    const archivedId = await createHabit(account, "Hábito arquivado");
    await habitCall(archive.POST, "POST", account, archivedId, "/archive");
    await postCancel(account);
    const expiredAt = (await subscriptionRow(harness.database, id)).periodEndAt + SECOND;

    await processDueSubscriptions(getDb(), expiredAt, simulated);

    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "FREE", pending: false });
    const archived = await habitRow(harness.database, archivedId);
    expect(archived?.hiddenAt).not.toBeNull();
    expect(archived?.hiddenReason).toBe("PLAN_DOWNGRADE");
    expect(archived?.removalScheduledAt).toBe(removalDateMicros(expiredAt));
    expect((await tombstone(harness.database, account.id, "HABIT", archivedId))?.reason).toBe("HIDDEN");
    expect(await accountSeq(harness.database, account.id)).toBe(3);
    expect(await (await getChoice(account)).json()).toEqual({ pending: false, removalAt: null, candidates: [] });
    const subscriptionBody = await (await getSubscription(account)).json();
    expect(subscriptionBody.hiddenHabitCount).toBe(1);
    expect(subscriptionBody.removalAt).toBe(epochMicrosToJson(removalDateMicros(expiredAt)));
  });

  it("with active habits, schedules the removal of all of them and blocks habit operations until the choice", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    const first = await createHabit(account, "Leitura");
    const second = await createHabit(account, "Caminhada");
    await postCancel(account);
    const seqBefore = await accountSeq(harness.database, account.id);
    const expiredAt = (await subscriptionRow(harness.database, id)).periodEndAt + SECOND;

    await processDueSubscriptions(getDb(), expiredAt, simulated);

    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "FREE", pending: true });
    for (const habitId of [first, second]) {
      const row = await habitRow(harness.database, habitId);
      expect(row?.removalScheduledAt).toBe(removalDateMicros(expiredAt));
      expect(row?.hiddenAt).toBeNull();
    }
    // Scheduling the removal takes no change number, as in Spring.
    expect(await accountSeq(harness.database, account.id)).toBe(seqBefore);
    const blocked = await call(habits.GET, "GET", "/api/v1/habits", { token: account.token });
    expect(blocked.status).toBe(409);
    expect((await blocked.json()).code).toBe("ACTIVE_HABIT_CHOICE_REQUIRED");
    expect((await getSubscription(account)).status).toBe(200);
  });
});
