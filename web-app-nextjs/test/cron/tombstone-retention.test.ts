import { describe, expect, it, vi } from "vitest";
import { getDb } from "@/server/db/client";
import { purgeExpiredTombstones } from "@/server/services/tombstone-cleanup-service";
import { setupApiTestDatabase } from "../support/api";
import { createAccount, createHabit, habit, habitCall } from "../habits/support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();
const now = () => BigInt(Date.now()) * BigInt(1000);
const TWO_DAYS = 2 * 86_400_000;

async function markerSeq(entityId: string) {
  const rows = await harness.database.client<{ change_seq: string }[]>`
    SELECT change_seq FROM app.sync_tombstone WHERE entity_id = ${entityId}`;
  return rows.length === 0 ? undefined : Number(rows[0].change_seq);
}

async function purgedThrough(accountId: string) {
  const [row] = await harness.database.client<{ seq: string }[]>`
    SELECT sync_purged_through_seq AS seq FROM app.user_account WHERE id = ${accountId}`;
  return Number(row.seq);
}

describe("purgeExpiredTombstones", () => {
  it("removes only markers older than the retention and records the highest removed number", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM" });
    const oldHabit = await createHabit(account, "Antigo");
    const recentHabit = await createHabit(account, "Recente");
    await habitCall(habit.DELETE, "DELETE", account, oldHabit);
    await habitCall(habit.DELETE, "DELETE", account, recentHabit);
    const oldSeq = await markerSeq(oldHabit);
    await harness.database.client`
      UPDATE app.sync_tombstone SET created_at = now() - interval '3 days' WHERE entity_id = ${oldHabit}`;
    const other = await createAccount(harness.database);
    const otherHabit = await createHabit(other, "Outra conta");
    await habitCall(habit.DELETE, "DELETE", other, otherHabit);

    expect(await purgeExpiredTombstones(getDb(), now(), TWO_DAYS)).toBe(1);

    expect(await markerSeq(oldHabit)).toBeUndefined();
    expect(await markerSeq(recentHabit)).toBeDefined();
    expect(await markerSeq(otherHabit)).toBeDefined();
    expect(await purgedThrough(account.id)).toBe(oldSeq);
    expect(await purgedThrough(other.id)).toBe(0);

    // Idempotent.
    expect(await purgeExpiredTombstones(getDb(), now(), TWO_DAYS)).toBe(0);
    expect(await purgedThrough(account.id)).toBe(oldSeq);
  });

  it("never moves the purged number backwards", async () => {
    const account = await createAccount(harness.database);
    const habitId = await createHabit(account, "Antigo");
    await habitCall(habit.DELETE, "DELETE", account, habitId);
    await harness.database.client`
      UPDATE app.sync_tombstone SET created_at = now() - interval '100 days' WHERE entity_id = ${habitId}`;
    await harness.database.client`UPDATE app.user_account SET sync_purged_through_seq = 1000 WHERE id = ${account.id}`;

    expect(await purgeExpiredTombstones(getDb(), now(), 90 * 86_400_000)).toBe(1);
    expect(await purgedThrough(account.id)).toBe(1000);
  });
});
