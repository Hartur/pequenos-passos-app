import { randomUUID } from "node:crypto";
import { describe, expect, it, vi } from "vitest";
import { setupApiTestDatabase } from "../support/api";
import {
  accountSeq,
  archive,
  createAccount,
  createHabit,
  createLog,
  daysFromToday,
  deleteLog,
  habitCall,
  listLogs,
  putLog,
  setChoicePending,
  today,
  tombstone,
} from "./support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();
const ZONE = "America/Fortaleza";

async function logCount(habitId: string): Promise<number> {
  const [row] = await harness.database.client<{ total: string }[]>`
    SELECT count(*) AS total FROM app.habit_log WHERE habit_id = ${habitId}`;
  return Number(row.total);
}

describe("habit log endpoints", () => {
  it("PUT is idempotent, a correction takes no slot and a deletion frees it", async () => {
    const account = await createAccount(harness.database, { timezone: ZONE });
    const habitId = await createHabit(account);
    const logId = randomUUID();
    const date = today(ZONE);
    const body = { date, timezone: ZONE, status: "DONE", source: "WEB", quantity: 1.5, durationMinutes: 15, observation: " feito " };

    const created = await putLog(account, habitId, logId, body);
    expect(created.status).toBe(201);
    const createdBody = await created.json();
    expect(createdBody).toEqual({
      id: logId,
      habitId,
      date,
      status: "DONE",
      quantity: 1.5,
      durationMinutes: 15,
      observation: "feito",
      source: "WEB",
      declaredAt: expect.any(String),
      occurredAt: null,
      createdAt: createdBody.declaredAt,
      updatedAt: createdBody.declaredAt,
      version: 1,
    });

    // Repeated clicks end in the same log.
    const repeated = await Promise.all([putLog(account, habitId, logId, body), putLog(account, habitId, logId, body)]);
    expect(repeated.map((response) => response.status)).toEqual([200, 200]);

    const corrected = await putLog(account, habitId, logId, { ...body, status: "PARTIALLY_DONE" });
    expect(corrected.status).toBe(200);
    const correctedBody = await corrected.json();
    expect(correctedBody).toMatchObject({ status: "PARTIALLY_DONE", version: 4, declaredAt: createdBody.declaredAt });
    expect(correctedBody.createdAt).toBe(createdBody.createdAt);
    expect(Date.parse(correctedBody.updatedAt)).toBeGreaterThan(Date.parse(createdBody.updatedAt));
    expect(await logCount(habitId)).toBe(1);

    const refused = await putLog(account, habitId, randomUUID(), body);
    expect(refused.status).toBe(409);
    expect(await refused.json()).toMatchObject({ code: "PLAN_LIMIT_DAILY_LOGS", limit: 1 });

    const listed = await listLogs(account, habitId, date, date);
    expect(listed.status).toBe(200);
    expect(await listed.json()).toEqual([correctedBody]);

    expect((await deleteLog(account, habitId, logId)).status).toBe(204);
    expect((await putLog(account, habitId, randomUUID(), { ...body, status: "NOT_DONE" })).status).toBe(201);
  });

  it("turns parallel first PUTs of the same id into one creation and corrections", async () => {
    const account = await createAccount(harness.database);
    const habitId = await createHabit(account);
    const logId = randomUUID();
    const statuses = await Promise.all(
      Array.from({ length: 3 }, () => putLog(account, habitId, logId, { date: today(), status: "DONE" }).then((r) => r.status)),
    );
    expect(statuses.sort()).toEqual([200, 200, 201]);
    expect(await logCount(habitId)).toBe(1);
  });

  it("never exceeds the daily limit under parallel creations", async () => {
    const free = await createAccount(harness.database);
    const freeHabit = await createHabit(free);
    const freeStatuses = await Promise.all(
      Array.from({ length: 4 }, () => putLog(free, freeHabit, randomUUID(), { date: today(), status: "DONE" }).then((r) => r.status)),
    );
    expect(freeStatuses.sort()).toEqual([201, 409, 409, 409]);

    const premium = await createAccount(harness.database, { plan: "PREMIUM" });
    const premiumHabit = await createHabit(premium);
    const premiumStatuses = await Promise.all(
      Array.from({ length: 8 }, () =>
        putLog(premium, premiumHabit, randomUUID(), { date: today(), status: "DONE" }).then((r) => r.status),
      ),
    );
    expect(premiumStatuses.filter((status) => status === 201)).toHaveLength(5);
    expect(await logCount(premiumHabit)).toBe(5);

    const sixth = await putLog(premium, premiumHabit, randomUUID(), { date: today(), status: "DONE" });
    expect(await sixth.json()).toMatchObject({ code: "PLAN_LIMIT_DAILY_LOGS", limit: 5 });
  });

  it("checks the daily limit when a correction moves the log to another day", async () => {
    const account = await createAccount(harness.database);
    const habitId = await createHabit(account);
    const yesterday = daysFromToday(-1);
    await createLog(account, habitId, yesterday);
    const logId = await createLog(account, habitId, today());

    const moved = await putLog(account, habitId, logId, { date: yesterday, status: "DONE" });
    expect(moved.status).toBe(409);
    expect((await moved.json()).code).toBe("PLAN_LIMIT_DAILY_LOGS");
    expect((await putLog(account, habitId, logId, { date: daysFromToday(-2), status: "DONE" })).status).toBe(200);
  });

  it("scopes logs to the account and to the habit", async () => {
    const owner = await createAccount(harness.database);
    const other = await createAccount(harness.database);
    const habitId = await createHabit(owner);
    const logId = await createLog(owner, habitId, today());

    const list = await listLogs(other, habitId, today(), today());
    expect(list.status).toBe(404);
    expect((await list.json()).code).toBe("HABIT_NOT_FOUND");
    expect((await putLog(other, habitId, logId, { date: today(), status: "NOT_DONE" })).status).toBe(404);
    expect((await deleteLog(other, habitId, logId)).status).toBe(404);

    // The log id of another account on one's own habit: already in use.
    const otherHabit = await createHabit(other);
    const taken = await putLog(other, otherHabit, logId, { date: today(), status: "DONE" });
    expect(taken.status).toBe(409);
    expect((await taken.json()).code).toBe("HABIT_LOG_ID_ALREADY_EXISTS");

    const [row] = await harness.database.client<{ status: string }[]>`SELECT status FROM app.habit_log WHERE id = ${logId}`;
    expect(row.status).toBe("DONE");
    expect((await deleteLog(owner, habitId, randomUUID())).status).toBe(404);
  });

  it("does not move an existing log id to another habit", async () => {
    const account = await createAccount(harness.database);
    const first = await createHabit(account, "Primeiro");
    const logId = await createLog(account, first, today());
    await habitCall(archive.POST, "POST", account, first, "/archive");
    const second = await createHabit(account, "Segundo");

    const moved = await putLog(account, second, logId, { date: today(), status: "NOT_DONE" });
    expect(moved.status).toBe(409);
    expect((await moved.json()).code).toBe("HABIT_LOG_ID_ALREADY_EXISTS");
  });

  it("refuses new logs on archived habits unless declared before archiving, and allows corrections", async () => {
    const account = await createAccount(harness.database);
    const habitId = await createHabit(account);
    const logId = await createLog(account, habitId, today());
    const beforeArchive = new Date(Date.now() - 60_000).toISOString();
    await habitCall(archive.POST, "POST", account, habitId, "/archive");

    const refused = await putLog(account, habitId, randomUUID(), { date: daysFromToday(-1), status: "DONE" });
    expect(refused.status).toBe(409);
    expect((await refused.json()).code).toBe("HABIT_ARCHIVED");
    const future = await putLog(account, habitId, randomUUID(), {
      date: daysFromToday(-1),
      status: "DONE",
      declaredAt: new Date(Date.now() + 60_000).toISOString(),
    });
    expect((await future.json()).code).toBe("HABIT_ARCHIVED");

    const offline = await putLog(account, habitId, randomUUID(), {
      date: daysFromToday(-1),
      status: "DONE",
      source: "ANDROID",
      declaredAt: beforeArchive,
    });
    expect(offline.status).toBe(201);
    expect(Date.parse((await offline.json()).declaredAt)).toBe(Date.parse(beforeArchive));

    expect((await putLog(account, habitId, logId, { date: today(), status: "PARTIALLY_DONE" })).status).toBe(200);
    expect((await deleteLog(account, habitId, logId)).status).toBe(204);
  });

  it("keeps the client's declaration moment with microseconds, never in the future", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM" });
    const habitId = await createHabit(account);
    const earlier = await putLog(account, habitId, randomUUID(), {
      date: today(),
      status: "DONE",
      declaredAt: "2020-01-02T03:04:05.123456789Z",
      occurredAt: "2020-01-02T03:00:00+03:00",
    });
    expect(await earlier.json()).toMatchObject({
      declaredAt: "2020-01-02T03:04:05.123456Z",
      occurredAt: "2020-01-02T00:00:00Z",
    });

    const future = await putLog(account, habitId, randomUUID(), {
      date: today(),
      status: "DONE",
      declaredAt: new Date(Date.now() + 86_400_000).toISOString(),
    });
    expect(Date.parse((await future.json()).declaredAt)).toBeLessThan(Date.now() + 5_000);
  });

  it("validates dates and time zones", async () => {
    const account = await createAccount(harness.database, { timezone: ZONE });
    const habitId = await createHabit(account);
    const tomorrow = daysFromToday(1, ZONE);

    expect((await putLog(account, habitId, randomUUID(), { date: tomorrow, timezone: ZONE, status: "DONE" })).status).toBe(201);
    const far = await putLog(account, habitId, randomUUID(), { date: daysFromToday(2, ZONE), timezone: ZONE, status: "DONE" });
    expect(far.status).toBe(400);
    expect((await far.json()).code).toBe("LOG_DATE_TOO_FAR_IN_FUTURE");
    const zone = await putLog(account, habitId, randomUUID(), { date: tomorrow, timezone: "invalid/zone", status: "DONE" });
    expect(zone.status).toBe(400);
    expect((await zone.json()).code).toBe("INVALID_TIMEZONE");

    const missing = await putLog(account, habitId, randomUUID(), { status: "DONE", durationMinutes: 1441 });
    expect(await missing.json()).toMatchObject({ code: "VALIDATION_FAILED", fields: ["date", "durationMinutes"] });
    const wrongStatus = await putLog(account, habitId, randomUUID(), { date: tomorrow, status: "MAYBE" });
    expect((await wrongStatus.json()).code).toBe("HTTP_400");

    const reversed = await listLogs(account, habitId, today(), daysFromToday(-1));
    expect(reversed.status).toBe(400);
    expect((await reversed.json()).code).toBe("INVALID_DATE_RANGE");
    const badQuery = await listLogs(account, habitId, "ontem", today());
    expect(badQuery.status).toBe(400);
    expect((await badQuery.json()).code).toBe("HTTP_400");
  });

  it("checks the version, keeps the creation source and counts changes with tombstones", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM" });
    const habitId = await createHabit(account);
    const logId = randomUUID();
    const date = today();

    const created = await putLog(account, habitId, logId, { date, status: "DONE", source: "NOTIFICATION" });
    expect(await created.json()).toMatchObject({ source: "NOTIFICATION", version: 1 });
    expect(await accountSeq(harness.database, account.id)).toBe(2);

    const corrected = await putLog(account, habitId, logId, { date, status: "PARTIALLY_DONE", source: "WEB" });
    expect(await corrected.json()).toMatchObject({ source: "NOTIFICATION", version: 2 });

    const stale = await putLog(account, habitId, logId, { date, status: "DONE", version: 1 });
    expect(stale.status).toBe(409);
    expect(await stale.json()).toMatchObject({ code: "VERSION_CONFLICT", currentVersion: 2 });
    expect(await (await putLog(account, habitId, logId, { date, status: "DONE", version: 2 })).json()).toMatchObject({ version: 3 });
    expect(await accountSeq(harness.database, account.id)).toBe(4);

    expect((await deleteLog(account, habitId, logId)).status).toBe(204);
    expect(await tombstone(harness.database, account.id, "HABIT_LOG", logId)).toEqual({ reason: "DELETED", version: 4, changeSeq: 5 });

    // Recreating a marked id (quick log of the same day) removes the marker.
    expect((await putLog(account, habitId, logId, { date, status: "DONE" })).status).toBe(201);
    expect(await tombstone(harness.database, account.id, "HABIT_LOG", logId)).toBeUndefined();
    expect(await accountSeq(harness.database, account.id)).toBe(6);
  });

  it("keeps the declaration order when an earlier premium log is corrected", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM" });
    const habitId = await createHabit(account);
    const morning = await createLog(account, habitId, today(), "DONE");
    await createLog(account, habitId, today(), "NOT_DONE");
    await putLog(account, habitId, morning, { date: today(), status: "PARTIALLY_DONE" });

    const listed = await (await listLogs(account, habitId, today(), today())).json();
    expect(listed.map((log: { id: string; status: string }) => [log.id === morning, log.status])).toEqual([
      [true, "PARTIALLY_DONE"],
      [false, "NOT_DONE"],
    ]);
  });

  it("does not show or accept logs of hidden habits", async () => {
    const account = await createAccount(harness.database);
    const habitId = await createHabit(account);
    const logId = await createLog(account, habitId, today());
    await harness.database.client`
      UPDATE app.habit SET hidden_at = now(), hidden_reason = 'PLAN_DOWNGRADE' WHERE id = ${habitId}`;

    expect((await listLogs(account, habitId, today(), today())).status).toBe(404);
    expect((await putLog(account, habitId, logId, { date: today(), status: "NOT_DONE" })).status).toBe(404);
    expect((await putLog(account, habitId, randomUUID(), { date: today(), status: "DONE" })).status).toBe(404);
    expect((await deleteLog(account, habitId, logId)).status).toBe(404);
  });

  it("blocks log reads and writes while the active habit choice is pending", async () => {
    const account = await createAccount(harness.database);
    const habitId = await createHabit(account);
    const logId = await createLog(account, habitId, today());
    await setChoicePending(harness.database, account.id);

    for (const response of [
      await listLogs(account, habitId, today(), today()),
      await putLog(account, habitId, logId, { date: today(), status: "PARTIALLY_DONE" }),
      await deleteLog(account, habitId, logId),
    ]) {
      expect(response.status).toBe(409);
      expect((await response.json()).code).toBe("ACTIVE_HABIT_CHOICE_REQUIRED");
    }
  });
});
