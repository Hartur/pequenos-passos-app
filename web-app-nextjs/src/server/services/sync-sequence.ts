import "server-only";
import { and, eq, sql } from "drizzle-orm";
import { syncTombstoneInApp, userAccountInApp } from "@/server/db/schema";
import type { Executor } from "./account-store";

/**
 * Change numbers and removal markers of the sync protocol (API specification,
 * section 13), ported from Spring's `ChangeSequenceService` and
 * `SyncTombstoneRepository`. Every accepted write on a habit or a log takes
 * one number and bumps the row's `version`, so the Android sync can later read
 * the changes by cursor.
 */

export const SyncEntityType = { HABIT: "HABIT", HABIT_LOG: "HABIT_LOG" } as const;
export type SyncEntityType = (typeof SyncEntityType)[keyof typeof SyncEntityType];

export const TombstoneReason = { DELETED: "DELETED", HIDDEN: "HIDDEN" } as const;
export type TombstoneReason = (typeof TombstoneReason)[keyof typeof TombstoneReason];

/**
 * Reserves `count` consecutive numbers of the account and returns the first.
 * The `UPDATE` locks the account row until the transaction ends, so the
 * numbers of one account follow the commit order and a device reading by
 * cursor never skips a change (a global sequence would allow that).
 */
export async function reserveChangeSeqs(tx: Executor, accountId: string, count: number): Promise<number> {
  const [row] = await tx
    .update(userAccountInApp)
    .set({ changeSeq: sql`${userAccountInApp.changeSeq} + ${count}` })
    .where(eq(userAccountInApp.id, accountId))
    .returning({ changeSeq: userAccountInApp.changeSeq });
  if (row === undefined) {
    throw new Error("Account not found while allocating a change number");
  }
  return Number(row.changeSeq) - count + 1;
}

/** Reserves the number of one changed row. */
export function nextChangeSeq(tx: Executor, accountId: string): Promise<number> {
  return reserveChangeSeqs(tx, accountId, 1);
}

/** Gives every log of the habit a new version and a new change number, so devices receive them again. */
export async function resendLogsOfHabit(tx: Executor, accountId: string, habitId: string): Promise<number> {
  const [countRow] = await tx.execute<{ total: string }>(
    sql`SELECT count(*) AS total FROM app.habit_log WHERE account_id = ${accountId} AND habit_id = ${habitId}`,
  );
  const total = Number(countRow?.total ?? 0);
  if (total === 0) {
    return 0;
  }
  const first = await reserveChangeSeqs(tx, accountId, total);
  await tx.execute(sql`
    UPDATE app.habit_log log SET version = log.version + 1, change_seq = numbered.seq
    FROM (SELECT id, ${first}::bigint + row_number() OVER (ORDER BY created_at, id) - 1 AS seq
          FROM app.habit_log WHERE account_id = ${accountId} AND habit_id = ${habitId}) numbered
    WHERE log.id = numbered.id`);
  return total;
}

export interface TombstoneInput {
  accountId: string;
  entityType: SyncEntityType;
  entityId: string;
  reason: TombstoneReason;
  version: number;
  changeSeq: number;
}

/** Records (or replaces) the removal marker of an entity. */
export async function recordTombstone(tx: Executor, tombstone: TombstoneInput): Promise<void> {
  await tx
    .insert(syncTombstoneInApp)
    .values({ ...tombstone, createdAt: sql`now()` })
    .onConflictDoUpdate({
      target: [syncTombstoneInApp.accountId, syncTombstoneInApp.entityType, syncTombstoneInApp.entityId],
      set: {
        reason: sql`excluded.reason`,
        version: sql`excluded.version`,
        changeSeq: sql`excluded.change_seq`,
        createdAt: sql`excluded.created_at`,
      },
    });
}

/** Removes the marker, when an entity is created again with the same identifier. */
export async function clearTombstone(
  tx: Executor,
  accountId: string,
  entityType: SyncEntityType,
  entityId: string,
): Promise<void> {
  await tx
    .delete(syncTombstoneInApp)
    .where(
      and(
        eq(syncTombstoneInApp.accountId, accountId),
        eq(syncTombstoneInApp.entityType, entityType),
        eq(syncTombstoneInApp.entityId, entityId),
      ),
    );
}

export type Tombstone = typeof syncTombstoneInApp.$inferSelect;

/** The marker of one entity, if any. */
export async function findTombstone(
  db: Executor,
  accountId: string,
  entityType: SyncEntityType,
  entityId: string,
): Promise<Tombstone | undefined> {
  const [row] = await db
    .select()
    .from(syncTombstoneInApp)
    .where(
      and(
        eq(syncTombstoneInApp.accountId, accountId),
        eq(syncTombstoneInApp.entityType, entityType),
        eq(syncTombstoneInApp.entityId, entityId),
      ),
    )
    .limit(1);
  return row;
}
