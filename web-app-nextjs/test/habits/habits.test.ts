import { randomUUID } from "node:crypto";
import { describe, expect, it, vi } from "vitest";
import { call, setupApiTestDatabase } from "../support/api";
import {
  accountSeq,
  archive,
  createAccount,
  createHabit,
  createHabitRequest,
  createLog,
  habit,
  habitCall,
  habits,
  setChoicePending,
  today,
  tombstone,
  unarchive,
} from "./support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();

describe("habit endpoints", () => {
  it("create, read, update and list with Spring's response fields", async () => {
    const account = await createAccount(harness.database, { timezone: "America/Fortaleza" });
    const id = randomUUID();

    const created = await createHabitRequest(account, {
      id,
      name: "  Ler  ",
      description: "   ",
      category: "aprendizado",
      unit: "páginas",
      goal: 10,
      frequency: "SELECTED_DAYS",
      daysOfWeek: [3, 1],
      context: "Após o café",
      preferredTime: "08:00",
    });
    expect(created.status).toBe(201);
    const body = await created.json();
    expect(body).toEqual({
      id,
      name: "Ler",
      description: null,
      category: "aprendizado",
      unit: "páginas",
      goal: 10,
      frequency: "SELECTED_DAYS",
      daysOfWeek: [1, 3],
      context: "Após o café",
      preferredTime: "08:00:00",
      startDate: today("America/Fortaleza"),
      archivedAt: null,
      createdAt: expect.stringMatching(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{3}|\.\d{6})?Z$/),
      updatedAt: body.createdAt,
      version: 1,
    });

    const read = await habitCall(habit.GET, "GET", account, id);
    expect(read.status).toBe(200);
    expect(await read.json()).toEqual(body);

    const updated = await habitCall(habit.PUT, "PUT", account, id, "", {
      name: "Ler mais",
      goal: "12.5",
      unit: "páginas",
      daysOfWeek: [],
      startDate: "2026-01-02",
    });
    expect(updated.status).toBe(200);
    expect(await updated.json()).toMatchObject({
      name: "Ler mais",
      goal: 12.5,
      frequency: "DAILY",
      daysOfWeek: [1, 2, 3, 4, 5, 6, 7],
      preferredTime: null,
      startDate: "2026-01-02",
      version: 2,
    });

    const list = await call(habits.GET, "GET", "/api/v1/habits", { token: account.token });
    expect((await list.json()).map((item: { id: string }) => item.id)).toEqual([id]);
  });

  it("accepts the web client's bodies: id and unknown fields on PUT, {} on archive and unarchive", async () => {
    const account = await createAccount(harness.database);
    const id = await createHabit(account);
    const updated = await habitCall(habit.PUT, "PUT", account, id, "", { id, name: "Ler", unknownField: true });
    expect(updated.status).toBe(200);
    expect((await habitCall(archive.POST, "POST", account, id, "/archive", {})).status).toBe(200);
    expect((await habitCall(unarchive.POST, "POST", account, id, "/unarchive", {})).status).toBe(200);
    const rounded = await habitCall(habit.PUT, "PUT", account, id, "", { name: "Ler", goal: "1.5000" });
    expect(await rounded.json()).toMatchObject({ code: "VALIDATION_FAILED", fields: ["goal"] });
  });

  it("keeps the goal history when the goal or the unit changes", async () => {
    const account = await createAccount(harness.database);
    const id = await createHabit(account, "Leitura", { goal: 10, unit: "páginas" });
    await habitCall(habit.PUT, "PUT", account, id, "", { name: "Leitura", goal: 10, unit: "páginas" });
    await habitCall(habit.PUT, "PUT", account, id, "", { name: "Leitura", goal: 15, unit: "páginas" });
    await habitCall(habit.PUT, "PUT", account, id, "", { name: "Leitura", goal: 15, unit: "minutos" });
    await habitCall(habit.PUT, "PUT", account, id, "", { name: "Leitura" });

    const periods = await harness.database.client<{ goal: string; unit: string | null; open: boolean }[]>`
      SELECT goal, unit, valid_until IS NULL AS open FROM app.habit_goal_history
      WHERE habit_id = ${id} ORDER BY valid_from`;
    expect(periods).toEqual([
      { goal: "10.000", unit: "páginas", open: false },
      { goal: "15.000", unit: "páginas", open: false },
      { goal: "15.000", unit: "minutos", open: false },
    ]);
  });

  it("scopes reads and writes to the authenticated account", async () => {
    const owner = await createAccount(harness.database);
    const other = await createAccount(harness.database);
    const id = await createHabit(owner);

    const read = await habitCall(habit.GET, "GET", other, id);
    expect(read.status).toBe(404);
    expect((await read.json()).code).toBe("HABIT_NOT_FOUND");
    expect(await (await call(habits.GET, "GET", "/api/v1/habits", { token: other.token })).json()).toEqual([]);
    expect((await habitCall(habit.PUT, "PUT", other, id, "", { name: "Outro" })).status).toBe(404);
    expect((await habitCall(archive.POST, "POST", other, id, "/archive")).status).toBe(404);
    expect((await habitCall(unarchive.POST, "POST", other, id, "/unarchive")).status).toBe(404);
    expect((await habitCall(habit.DELETE, "DELETE", other, id)).status).toBe(404);

    // The id belongs to another account: it cannot be reused.
    const taken = await createHabitRequest(other, { id, name: "Cópia" });
    expect(taken.status).toBe(409);
    expect((await taken.json()).code).toBe("HABIT_ID_ALREADY_EXISTS");

    const [row] = await harness.database.client<{ name: string; version: string }[]>`
      SELECT name, version FROM app.habit WHERE id = ${id}`;
    expect(row).toEqual({ name: "Leitura", version: "1" });
  });

  it("reuses the free plan's slot after archiving and refuses to reactivate over the limit", async () => {
    const account = await createAccount(harness.database);
    const first = await createHabit(account, "Primeiro");

    const refused = await createHabitRequest(account, { name: "Segundo" });
    expect(refused.status).toBe(409);
    expect(await refused.json()).toMatchObject({ code: "PLAN_LIMIT_ACTIVE_HABITS", limit: 1 });

    const archived = await habitCall(archive.POST, "POST", account, first, "/archive");
    expect(archived.status).toBe(200);
    expect((await archived.json()).archivedAt).toEqual(expect.any(String));

    const second = await createHabit(account, "Segundo");
    const reactivate = await habitCall(unarchive.POST, "POST", account, first, "/unarchive");
    expect(reactivate.status).toBe(409);
    expect(await reactivate.json()).toMatchObject({ code: "PLAN_LIMIT_ACTIVE_HABITS", limit: 1 });

    const list = await (await call(habits.GET, "GET", "/api/v1/habits", { token: account.token })).json();
    expect(list.map((item: { id: string }) => item.id)).toEqual([first, second]); // archived_at ASC puts nulls last, as in Spring
  });

  it("never exceeds the active-habit limit under parallel creations", async () => {
    const free = await createAccount(harness.database);
    const freeStatuses = await Promise.all(
      Array.from({ length: 4 }, (_, index) => createHabitRequest(free, { name: `Hábito ${index}` }).then((r) => r.status)),
    );
    expect(freeStatuses.sort()).toEqual([201, 409, 409, 409]);

    const premium = await createAccount(harness.database, { plan: "PREMIUM" });
    await harness.database.client`
      INSERT INTO app.habit (id, account_id, name, start_date, change_seq)
      SELECT gen_random_uuid(), ${premium.id}, 'Existente ' || n, current_date, 0 FROM generate_series(1, 28) n`;
    const premiumStatuses = await Promise.all(
      Array.from({ length: 5 }, (_, index) => createHabitRequest(premium, { name: `Novo ${index}` }).then((r) => r.status)),
    );
    expect(premiumStatuses.filter((status) => status === 201)).toHaveLength(2);
    const [{ total }] = await harness.database.client<{ total: string }[]>`
      SELECT count(*) AS total FROM app.habit WHERE account_id = ${premium.id} AND archived_at IS NULL`;
    expect(Number(total)).toBe(30);
  });

  it("validates bodies and parameters like Spring", async () => {
    const account = await createAccount(harness.database);

    const schedule = await createHabitRequest(account, { name: "Leitura", frequency: "SELECTED_DAYS", daysOfWeek: [1, 8] });
    expect(schedule.status).toBe(400);
    expect((await schedule.json()).code).toBe("INVALID_HABIT_SCHEDULE");

    const blank = await createHabitRequest(account, { name: " ", goal: 0, description: "x".repeat(501) });
    expect(blank.status).toBe(400);
    expect(await blank.json()).toMatchObject({ code: "VALIDATION_FAILED", fields: ["name", "description", "goal"] });

    const wrongType = await createHabitRequest(account, { name: "Leitura", goal: "dez" });
    expect(wrongType.status).toBe(400);
    expect((await wrongType.json()).code).toBe("HTTP_400");

    const badPath = await habitCall(habit.GET, "GET", account, "not-a-uuid");
    expect(badPath.status).toBe(400);
    expect((await badPath.json()).code).toBe("HTTP_400");

    const anonymous = await call(habits.GET, "GET", "/api/v1/habits");
    expect(anonymous.status).toBe(401);

    const method = await call(habits.DELETE, "DELETE", "/api/v1/habits", { token: account.token });
    expect(method.status).toBe(405);
    expect(method.headers.get("allow")).toBe("GET, POST");
  });

  it("checks the optional version and counts every change on the account", async () => {
    const account = await createAccount(harness.database);
    const id = await createHabit(account);
    expect(await accountSeq(harness.database, account.id)).toBe(1);

    await habitCall(habit.PUT, "PUT", account, id, "", { name: "Leitura 2" });
    const stale = await habitCall(habit.PUT, "PUT", account, id, "", { name: "X", version: 1 });
    expect(stale.status).toBe(409);
    expect(await stale.json()).toMatchObject({ code: "VERSION_CONFLICT", currentVersion: 2 });
    expect((await habitCall(habit.PUT, "PUT", account, id, "", { name: "Y", version: 2 })).status).toBe(200);

    const archived = await habitCall(archive.POST, "POST", account, id, "/archive");
    expect((await archived.json()).version).toBe(4);
    // Archiving an archived habit changes nothing and takes no number.
    await habitCall(archive.POST, "POST", account, id, "/archive");
    expect(await accountSeq(harness.database, account.id)).toBe(4);
    const reactivated = await habitCall(unarchive.POST, "POST", account, id, "/unarchive");
    expect((await reactivated.json()).version).toBe(5);

    const [row] = await harness.database.client<{ change_seq: string; version: string }[]>`
      SELECT change_seq, version FROM app.habit WHERE id = ${id}`;
    expect(row).toEqual({ change_seq: "5", version: "5" });

    expect((await habitCall(habit.DELETE, "DELETE", account, id)).status).toBe(204);
    expect(await accountSeq(harness.database, account.id)).toBe(6);
    expect(await tombstone(harness.database, account.id, "HABIT", id)).toEqual({ reason: "DELETED", version: 6, changeSeq: 6 });

    // Creating the id again removes the marker.
    await createHabit(account, "De volta", { id });
    expect(await tombstone(harness.database, account.id, "HABIT", id)).toBeUndefined();
  });

  it("gives parallel writes of one account distinct, consecutive change numbers", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM" });
    await Promise.all(Array.from({ length: 8 }, (_, index) => createHabitRequest(account, { name: `Hábito ${index}` })));
    const rows = await harness.database.client<{ change_seq: string }[]>`
      SELECT change_seq FROM app.habit WHERE account_id = ${account.id} ORDER BY change_seq`;
    expect(rows.map((row) => Number(row.change_seq))).toEqual([1, 2, 3, 4, 5, 6, 7, 8]);
  });

  it("deletes the habit with its logs and goal history, and nothing else", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM" });
    const removed = await createHabit(account, "Removido", { goal: 5 });
    const kept = await createHabit(account, "Mantido", { goal: 5 });
    await createLog(account, removed, today());
    await createLog(account, kept, today());

    expect((await habitCall(habit.DELETE, "DELETE", account, removed)).status).toBe(204);
    const counts = await harness.database.client<{ habits: string; logs: string; goals: string }[]>`
      SELECT (SELECT count(*) FROM app.habit) AS habits, (SELECT count(*) FROM app.habit_log) AS logs,
             (SELECT count(*) FROM app.habit_goal_history) AS goals`;
    expect(counts[0]).toEqual({ habits: "1", logs: "1", goals: "1" });
  });

  it("hides habits hidden after the end of premium from every read and write", async () => {
    const account = await createAccount(harness.database);
    const id = await createHabit(account);
    await harness.database.client`
      UPDATE app.habit SET hidden_at = now(), hidden_reason = 'PLAN_DOWNGRADE', archived_at = now() WHERE id = ${id}`;

    expect(await (await call(habits.GET, "GET", "/api/v1/habits", { token: account.token })).json()).toEqual([]);
    expect((await habitCall(habit.GET, "GET", account, id)).status).toBe(404);
    expect((await habitCall(habit.PUT, "PUT", account, id, "", { name: "X" })).status).toBe(404);
    expect((await habitCall(unarchive.POST, "POST", account, id, "/unarchive")).status).toBe(404);
    expect((await habitCall(habit.DELETE, "DELETE", account, id)).status).toBe(404);
    // A hidden habit does not use the active-habit slot.
    expect((await createHabitRequest(account, { name: "Novo" })).status).toBe(201);
  });

  it("blocks habit reads and writes while the active habit choice is pending", async () => {
    const account = await createAccount(harness.database);
    const id = await createHabit(account);
    await setChoicePending(harness.database, account.id);

    const responses = [
      await call(habits.GET, "GET", "/api/v1/habits", { token: account.token }),
      await createHabitRequest(account, { name: "Novo" }),
      await habitCall(habit.GET, "GET", account, id),
      await habitCall(habit.PUT, "PUT", account, id, "", { name: "X" }),
      await habitCall(archive.POST, "POST", account, id, "/archive"),
      await habitCall(unarchive.POST, "POST", account, id, "/unarchive"),
      await habitCall(habit.DELETE, "DELETE", account, id),
    ];
    for (const response of responses) {
      expect(response.status).toBe(409);
      expect((await response.json()).code).toBe("ACTIVE_HABIT_CHOICE_REQUIRED");
    }
  });
});
