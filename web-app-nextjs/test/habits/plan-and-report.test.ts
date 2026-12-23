import { describe, expect, it, vi } from "vitest";
import * as plan from "@/app/api/v1/me/plan/route";
import * as report from "@/app/api/v1/reports/daily/route";
import { call, setupApiTestDatabase } from "../support/api";
import { archive, createAccount, createHabit, createLog, daysFromToday, habitCall, setChoicePending, today, type TestAccount } from "./support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();
const ZONE = "America/Fortaleza";

function getPlan(account: TestAccount) {
  return call(plan.GET, "GET", "/api/v1/me/plan", { token: account.token });
}

function getReport(account: TestAccount, from: string, to: string) {
  return call(report.GET, "GET", `/api/v1/reports/daily?from=${from}&to=${to}`, { token: account.token });
}

async function createLogs(account: TestAccount, habitId: string, date: string, count: number) {
  for (let index = 0; index < count; index++) {
    await createLog(account, habitId, date, "DONE", { timezone: ZONE });
  }
}

describe("GET /me/plan", () => {
  it("reports the free plan with zero usage for a new account", async () => {
    const account = await createAccount(harness.database);
    const response = await getPlan(account);
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({
      plan: "FREE",
      limits: { activeHabits: 1, dailyLogsPerHabit: 1 },
      usage: { activeHabits: 0, dailyLogs: 0, dailyLogsByHabit: [] },
    });
  });

  it("counts today's logs per habit in the account's zone next to the total", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM", timezone: ZONE });
    const reading = await createHabit(account, "Leitura");
    const walking = await createHabit(account, "Caminhada");
    const water = await createHabit(account, "Água");
    const notToday = await createHabit(account, "Meditação");
    const hidden = await createHabit(account, "Oculto");
    await createLogs(account, reading, today(ZONE), 3);
    await createLogs(account, walking, today(ZONE), 2);
    await createLogs(account, water, today(ZONE), 1);
    await createLogs(account, hidden, today(ZONE), 1);
    await createLogs(account, reading, daysFromToday(-1, ZONE), 2);
    await createLogs(account, notToday, daysFromToday(-1, ZONE), 1);
    await habitCall(archive.POST, "POST", account, walking, "/archive");
    await harness.database.client`
      UPDATE app.habit SET hidden_at = now(), hidden_reason = 'PLAN_DOWNGRADE' WHERE id = ${hidden}`;

    const body = await (await getPlan(account)).json();
    expect(body).toEqual({
      plan: "PREMIUM",
      limits: { activeHabits: 30, dailyLogsPerHabit: 5 },
      usage: {
        activeHabits: 3,
        dailyLogs: 6,
        // Archived habits first (archived_at ASC, nulls last), then by creation, as in Spring.
        dailyLogsByHabit: [
          { habitId: walking, count: 2 },
          { habitId: reading, count: 3 },
          { habitId: water, count: 1 },
        ],
      },
    });
  });

  it("is still available while the active habit choice is pending", async () => {
    const account = await createAccount(harness.database);
    await setChoicePending(harness.database, account.id);
    expect((await getPlan(account)).status).toBe(200);
  });
});

describe("GET /reports/daily", () => {
  it("shows NO_RECORD on days without logs, distinct from NOT_DONE", async () => {
    const account = await createAccount(harness.database, { timezone: ZONE });
    const habitId = await createHabit(account, "Leitura", { frequency: "SELECTED_DAYS", daysOfWeek: [2, 4] });
    await createLog(account, habitId, today(ZONE), "NOT_DONE");

    const response = await getReport(account, daysFromToday(-1, ZONE), today(ZONE));
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({
      from: daysFromToday(-1, ZONE),
      to: today(ZONE),
      habits: [
        {
          id: habitId,
          name: "Leitura",
          frequency: "SELECTED_DAYS",
          daysOfWeek: [2, 4],
          archived: false,
          days: [
            { date: daysFromToday(-1, ZONE), statuses: ["NO_RECORD"] },
            { date: today(ZONE), statuses: ["NOT_DONE"] },
          ],
        },
      ],
    });
  });

  it("keeps several premium statuses of a day in declaration order", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM" });
    const habitId = await createHabit(account, "Caminhada");
    await createLog(account, habitId, today(), "PARTIALLY_DONE");
    await createLog(account, habitId, today(), "DONE");
    await createLog(account, habitId, today(), "NOT_DONE", { declaredAt: "2020-01-01T00:00:00Z" });

    const body = await (await getReport(account, today(), today())).json();
    expect(body.habits[0].days[0].statuses).toEqual(["NOT_DONE", "PARTIALLY_DONE", "DONE"]);
  });

  it("is scoped to the account, hides hidden habits and validates the period", async () => {
    const owner = await createAccount(harness.database);
    const other = await createAccount(harness.database);
    const habitId = await createHabit(owner, "Estudo");

    expect(await (await getReport(other, today(), today())).json()).toMatchObject({ habits: [] });

    await habitCall(archive.POST, "POST", owner, habitId, "/archive");
    expect((await (await getReport(owner, today(), today())).json()).habits[0].archived).toBe(true);
    await harness.database.client`
      UPDATE app.habit SET hidden_at = now(), hidden_reason = 'PLAN_DOWNGRADE' WHERE id = ${habitId}`;
    expect((await (await getReport(owner, today(), today())).json()).habits).toEqual([]);

    const reversed = await getReport(owner, today(), daysFromToday(-1));
    expect(reversed.status).toBe(400);
    expect((await reversed.json()).code).toBe("INVALID_DATE_RANGE");

    const tooLong = await getReport(owner, daysFromToday(-366), today());
    expect(tooLong.status).toBe(400);
    expect((await tooLong.json()).code).toBe("REPORT_PERIOD_TOO_LARGE");
    expect((await getReport(owner, daysFromToday(-365), today())).status).toBe(200);

    const missing = await call(report.GET, "GET", `/api/v1/reports/daily?from=${today()}`, { token: owner.token });
    expect(missing.status).toBe(400);
    expect(await missing.json()).toMatchObject({ code: "HTTP_400", detail: "Required parameter 'to' is not present." });
  });

  it("is blocked until the active habit choice is resolved", async () => {
    const account = await createAccount(harness.database);
    await setChoicePending(harness.database, account.id);
    const response = await getReport(account, today(), today());
    expect(response.status).toBe(409);
    expect((await response.json()).code).toBe("ACTIVE_HABIT_CHOICE_REQUIRED");
  });
});
