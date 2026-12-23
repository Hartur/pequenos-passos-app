import { randomUUID } from "node:crypto";
import { describe, expect, it, vi } from "vitest";
import * as subscriptionsCron from "@/app/api/cron/subscriptions/route";
import * as maintenanceCron from "@/app/api/cron/maintenance/route";
import { call, setupApiTestDatabase } from "../support/api";
import { accountSeq, createAccount, createHabit } from "../habits/support";
import { accountRow, habitRow, subscribe } from "../subscription/support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const CRON_SECRET = "0123456789abcdef".repeat(4);
process.env.CRON_SECRET = CRON_SECRET;

const harness = setupApiTestDatabase();
const authorized = { headers: { authorization: `Bearer ${CRON_SECRET}` } };

describe("cron routes", () => {
  it.each([
    ["subscriptions", subscriptionsCron],
    ["maintenance", maintenanceCron],
  ])("/api/cron/%s answers 401 without the exact bearer secret", async (name, route) => {
    const path = `/api/cron/${name}`;
    for (const headers of [{} as Record<string, string>, { authorization: `Bearer ${CRON_SECRET}x` }, { authorization: CRON_SECRET }, { authorization: "Bearer " }]) {
      const response = await call(route.GET, "GET", path, { headers });
      expect(response.status).toBe(401);
      expect(await response.text()).toBe("");
    }
    expect((await call(route.POST, "POST", path)).status).toBe(401);
    const wrongMethod = await call(route.POST, "POST", path, authorized);
    expect(wrongMethod.status).toBe(405);
    expect(wrongMethod.headers.get("allow")).toBe("GET");
  });

  it("subscriptions runs the expiration job and reports only counts", async () => {
    const account = await createAccount(harness.database);
    const id = await subscribe(account);
    await harness.database.client`
      UPDATE app.subscription SET status = 'CANCELED', cancel_at_period_end = true,
        period_start_at = now() - interval '31 days', period_end_at = now() - interval '1 day'
      WHERE id = ${id}`;

    const response = await call(subscriptionsCron.GET, "GET", "/api/cron/subscriptions", authorized);

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ tasks: [{ name: "subscriptions", ok: true, counts: { processed: 1 } }] });
    expect(await accountRow(harness.database, account.id)).toEqual({ plan: "FREE", pending: false });
  });

  it("maintenance removes due hidden habits and purges old markers", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM" });
    const kept = await createHabit(account, "Mantido");
    const hidden = await createHabit(account, "Ocultado");
    await harness.database.client`
      UPDATE app.habit SET hidden_at = now() - interval '91 days', hidden_reason = 'PLAN_DOWNGRADE',
        removal_scheduled_at = now() - interval '1 day'
      WHERE id = ${hidden}`;
    const seq = await accountSeq(harness.database, account.id);
    await harness.database.client`
      INSERT INTO app.sync_tombstone (account_id, entity_type, entity_id, reason, version, change_seq, created_at)
      VALUES (${account.id}, 'HABIT', ${hidden}, 'HIDDEN', 2, ${seq}, now() - interval '91 days')`;
    await harness.database.client`
      INSERT INTO app.data_export_request (id, account_id, status, created_at, expires_at)
      VALUES (${randomUUID()}, ${account.id}, 'FAILED', now() - interval '8 days', now() - interval '1 day')`;

    const response = await call(maintenanceCron.GET, "GET", "/api/cron/maintenance", authorized);

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({
      tasks: [
        { name: "hiddenHabitRemoval", ok: true, counts: { removed: 1 } },
        { name: "syncTombstoneCleanup", ok: true, counts: { purged: 1 } },
        { name: "dataExportRecovery", ok: true, counts: { regenerated: 0, failed: 0 } },
        { name: "dataExportCleanup", ok: true, counts: { deleted: 1 } },
      ],
    });
    expect(await habitRow(harness.database, hidden)).toBeUndefined();
    expect(await habitRow(harness.database, kept)).toBeDefined();
  });
});
