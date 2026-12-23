import { randomUUID } from "node:crypto";
import { describe, expect, it, vi } from "vitest";
import { getDb } from "@/server/db/client";
import { SimulatedPaymentGateway } from "@/server/payment/simulated-payment-gateway";
import { processDueRemovals } from "@/server/services/habit-removal-service";
import { processDueSubscriptions } from "@/server/services/subscription-service";
import { epochMicrosToJson } from "@/server/time/micro-instant";
import { call, setupApiTestDatabase } from "../support/api";
import {
  accountSeq,
  archive,
  createAccount,
  createHabit,
  createLog,
  daysFromToday,
  habitCall,
  today,
  tombstone,
  type TestAccount,
} from "../habits/support";
import {
  accountRow,
  activeHabit,
  getChoice,
  getSubscription,
  goalHistoryCount,
  habitRow,
  logRow,
  postCancel,
  postChoice,
  postSubscribe,
  rowCount,
  SECOND,
  subscribe,
  subscriptionRow,
} from "./support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();
const simulated = { gateway: new SimulatedPaymentGateway(), periodMillis: 30 * 86_400_000 };
const withGoal = { unit: "minutos", goal: 10 };

/** Cancels the account's subscription and runs the expiration job right after its period end. */
async function expire(account: TestAccount, subscriptionId: string) {
  await postCancel(account);
  const expiredAt = (await subscriptionRow(harness.database, subscriptionId)).periodEndAt + SECOND;
  await processDueSubscriptions(getDb(), expiredAt, simulated);
  return expiredAt;
}

describe("/me/active-habit", () => {
  it("answers not pending outside a plan change", async () => {
    const account = await createAccount(harness.database);
    expect(await (await getChoice(account)).json()).toEqual({ pending: false, removalAt: null, candidates: [] });
    const choice = await postChoice(account, { habitId: randomUUID() });
    expect(choice.status).toBe(409);
    expect((await choice.json()).code).toBe("ACTIVE_HABIT_ALREADY_CHOSEN");
    expect((await call(activeHabit.GET, "GET", "/api/v1/me/active-habit")).status).toBe(401);
  });

  it("choice hides the others, is accepted once, and removal deletes only the hidden habit and its data", async () => {
    const account = await createAccount(harness.database);
    const subscriptionId = await subscribe(account);
    const keepId = await createHabit(account, "Leitura", withGoal);
    const removeId = await createHabit(account, "Caminhada", withGoal);
    const archivedId = await createHabit(account, "Arquivado");
    await habitCall(archive.POST, "POST", account, archivedId, "/archive");
    const keepLog = await createLog(account, keepId, today());
    const removeLog = await createLog(account, removeId, daysFromToday(-1));
    // Another premium account, whose data must survive the removal.
    const other = await createAccount(harness.database);
    await subscribe(other);
    const otherHabit = await createHabit(other, "Meditação", withGoal);
    const otherLog = await createLog(other, otherHabit, today());

    const expiredAt = await expire(account, subscriptionId);

    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "FREE", pending: true });
    const choice = await (await getChoice(account)).json();
    const removalAt = (await habitRow(harness.database, removeId))?.removalScheduledAt as bigint;
    expect(choice).toEqual({
      pending: true,
      removalAt: epochMicrosToJson(removalAt),
      candidates: [
        { id: keepId, name: "Leitura", category: null, lastLogDate: today(), removalScheduledAt: epochMicrosToJson(removalAt) },
        { id: removeId, name: "Caminhada", category: null, lastLogDate: daysFromToday(-1), removalScheduledAt: epochMicrosToJson(removalAt) },
      ],
    });
    expect(removalAt > expiredAt).toBe(true);
    const seqBefore = await accountSeq(harness.database, account.id);

    const chosen = await postChoice(account, { habitId: keepId });

    expect(chosen.status).toBe(204);
    // One number for the kept habit and one per hidden habit (the archived one included).
    expect(await accountSeq(harness.database, account.id)).toBe(seqBefore + 3);
    const hidden = await habitRow(harness.database, removeId);
    expect(hidden).toMatchObject({ hiddenReason: "PLAN_DOWNGRADE", removalScheduledAt: removalAt });
    expect(hidden?.hiddenAt).not.toBeNull();
    expect(await tombstone(harness.database, account.id, "HABIT", removeId)).toEqual({
      reason: "HIDDEN",
      version: hidden?.version,
      changeSeq: hidden?.changeSeq,
    });
    expect(await tombstone(harness.database, account.id, "HABIT", keepId)).toBeUndefined();
    expect((await habitRow(harness.database, keepId))?.removalScheduledAt).toBeNull();
    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "FREE", pending: false });
    const subscriptionBody = await (await getSubscription(account)).json();
    expect(subscriptionBody).toMatchObject({ hiddenHabitCount: 2, removalAt: epochMicrosToJson(removalAt) });
    const again = await postChoice(account, { habitId: removeId });
    expect(again.status).toBe(409);
    expect((await again.json()).code).toBe("ACTIVE_HABIT_ALREADY_CHOSEN");

    expect(await processDueRemovals(getDb(), removalAt - SECOND)).toBe(0);
    expect(await processDueRemovals(getDb(), removalAt + SECOND)).toBe(2);

    expect(await habitRow(harness.database, keepId)).toBeDefined();
    expect(await logRow(harness.database, keepLog)).toBeDefined();
    expect(await goalHistoryCount(harness.database, keepId)).toBe(1);
    expect(await habitRow(harness.database, removeId)).toBeUndefined();
    expect(await logRow(harness.database, removeLog)).toBeUndefined();
    expect(await goalHistoryCount(harness.database, removeId)).toBe(0);
    expect(await habitRow(harness.database, archivedId)).toBeUndefined();
    expect(await rowCount(harness.database, "habit", account.id)).toBe(1);
    expect(await rowCount(harness.database, "habit_log", account.id)).toBe(1);
    expect(await rowCount(harness.database, "habit_goal_history", account.id)).toBe(1);
    expect(await rowCount(harness.database, "subscription", account.id)).toBe(1);
    expect(await rowCount(harness.database, "habit", other.id)).toBe(1);
    expect(await logRow(harness.database, otherLog)).toBeDefined();
    expect(await goalHistoryCount(harness.database, otherHabit)).toBe(1);
    expect(await accountRow(harness.database, other.id)).toEqual({ plan: "PREMIUM", pending: false });
    // Idempotent: a second run removes nothing more.
    expect(await processDueRemovals(getDb(), removalAt + SECOND)).toBe(0);
    expect(await rowCount(harness.database, "habit", account.id)).toBe(1);
  });

  it("validates the body and refuses habits that cannot be chosen", async () => {
    const account = await createAccount(harness.database);
    const subscriptionId = await subscribe(account);
    await createHabit(account, "Leitura");
    const archivedId = await createHabit(account, "Arquivado");
    await habitCall(archive.POST, "POST", account, archivedId, "/archive");
    const foreign = await createAccount(harness.database);
    await subscribe(foreign);
    const foreignHabit = await createHabit(foreign, "Outra conta");
    await expire(account, subscriptionId);

    const missing = await postChoice(account, {});
    expect(missing.status).toBe(400);
    expect((await missing.json()).code).toBe("VALIDATION_FAILED");
    const malformed = await postChoice(account, { habitId: "abc" });
    expect(malformed.status).toBe(400);
    expect((await malformed.json()).code).toBe("HTTP_400");
    for (const habitId of [randomUUID(), archivedId, foreignHabit]) {
      const response = await postChoice(account, { habitId });
      expect(response.status).toBe(404);
      expect(await response.json()).toMatchObject({ code: "HABIT_NOT_FOUND", detail: "O hábito escolhido não foi encontrado." });
    }
    expect((await accountRow(harness.database, account.id)).pending).toBe(true);
  });

  it("subscribing again restores hidden habits as archived and resends them and their logs", async () => {
    const account = await createAccount(harness.database);
    const subscriptionId = await subscribe(account);
    const kept = await createHabit(account, "Mantido");
    const hidden = await createHabit(account, "Ocultado");
    const hiddenLog1 = await createLog(account, hidden, today());
    const hiddenLog2 = await createLog(account, hidden, daysFromToday(-1));
    await expire(account, subscriptionId);
    expect((await postChoice(account, { habitId: kept })).status).toBe(204);
    const afterHide = await accountSeq(harness.database, account.id);
    const logSeqBefore = (await logRow(harness.database, hiddenLog1))?.changeSeq as number;

    const again = await postSubscribe(account);

    expect(again.status).toBe(200);
    expect(await again.json()).toMatchObject({ status: "ACTIVE", hiddenHabitCount: 0, removalAt: null });
    expect(await rowCount(harness.database, "subscription", account.id)).toBe(2);
    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "PREMIUM", pending: false });
    const restored = await habitRow(harness.database, hidden);
    expect(restored).toMatchObject({ hiddenAt: null, hiddenReason: null, removalScheduledAt: null });
    expect(restored?.archivedAt).not.toBeNull();
    expect(restored?.changeSeq).toBe(afterHide + 1);
    expect(await tombstone(harness.database, account.id, "HABIT", hidden)).toBeUndefined();
    const log1 = await logRow(harness.database, hiddenLog1);
    const log2 = await logRow(harness.database, hiddenLog2);
    expect(log1?.version).toBe(2);
    expect(log1?.changeSeq).toBeGreaterThan(Math.max(afterHide, logSeqBefore));
    expect(log2?.changeSeq).toBeGreaterThan(afterHide);
    expect(log2?.changeSeq).not.toBe(log1?.changeSeq);
    expect(await accountSeq(harness.database, account.id)).toBe(afterHide + 3);
    expect((await habitRow(harness.database, kept))?.archivedAt).toBeNull();
  });

  it("without a choice by the removal date, keeps the most recently logged habit", async () => {
    const account = await createAccount(harness.database);
    const subscriptionId = await subscribe(account);
    const older = await createHabit(account, "Hábito antigo");
    const recent = await createHabit(account, "Hábito recente");
    const noLogs = await createHabit(account, "Sem registros");
    const oldLog = await createLog(account, older, daysFromToday(-3));
    const recentLog = await createLog(account, recent, today());
    await expire(account, subscriptionId);
    const removalAt = (await habitRow(harness.database, older))?.removalScheduledAt as bigint;
    expect((await (await getChoice(account)).json()).candidates.map((candidate: { id: string }) => candidate.id)).toEqual([
      // Spring's order: habits without logs first (DESC puts nulls first in PostgreSQL), then the most recent log.
      noLogs,
      recent,
      older,
    ]);

    expect(await processDueRemovals(getDb(), removalAt + SECOND)).toBe(2);

    expect(await habitRow(harness.database, recent)).toMatchObject({ hiddenAt: null, removalScheduledAt: null });
    expect(await habitRow(harness.database, older)).toBeUndefined();
    expect(await habitRow(harness.database, noLogs)).toBeUndefined();
    expect(await logRow(harness.database, oldLog)).toBeUndefined();
    expect(await logRow(harness.database, recentLog)).toBeDefined();
    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "FREE", pending: false });
  });

  it("without any log, the removal keeps the oldest habit", async () => {
    const account = await createAccount(harness.database);
    const subscriptionId = await subscribe(account);
    const first = await createHabit(account, "Primeiro");
    const second = await createHabit(account, "Segundo");
    await expire(account, subscriptionId);
    const removalAt = (await habitRow(harness.database, first))?.removalScheduledAt as bigint;

    await processDueRemovals(getDb(), removalAt + SECOND);

    expect(await habitRow(harness.database, first)).toBeDefined();
    expect(await habitRow(harness.database, second)).toBeUndefined();
  });
});
