import "server-only";
import { asc, eq, lt, sql } from "drizzle-orm";
import type { Database } from "@/server/db/client";
import { syncTombstoneInApp, userAccountInApp } from "@/server/db/schema";
import { getServerEnv } from "@/server/env";
import { describeErrorForLog } from "@/server/http/route";
import { epochMicrosToIso, type EpochMicros } from "@/server/time/micro-instant";
import type { Executor } from "./account-store";

/**
 * Retention of the sync removal markers (API specification, section 13),
 * ported from Spring's `SyncService.purgeExpiredTombstones`: markers older
 * than `SYNC_TOMBSTONE_RETENTION` are removed, and the account records the
 * highest change number removed (`sync_purged_through_seq`), so older
 * cursors must restart the reading.
 */

async function purgeAccount(tx: Executor, accountId: string, cutoff: string): Promise<number> {
  // Same lock order as the writers: the account row first, so no marker is re-recorded meanwhile.
  await tx.select({ id: userAccountInApp.id }).from(userAccountInApp).where(eq(userAccountInApp.id, accountId)).for("update");
  const [purge] = await tx.execute<{ total: string; highest: string }>(sql`
    WITH deleted AS (
      DELETE FROM app.sync_tombstone WHERE account_id = ${accountId} AND created_at < ${cutoff}::timestamptz
      RETURNING change_seq
    )
    SELECT count(*) AS total, coalesce(max(change_seq), 0) AS highest FROM deleted`);
  const total = Number(purge?.total ?? 0);
  if (total === 0) {
    return 0;
  }
  await tx
    .update(userAccountInApp)
    .set({ syncPurgedThroughSeq: sql`greatest(${userAccountInApp.syncPurgedThroughSeq}, ${Number(purge.highest)})` })
    .where(eq(userAccountInApp.id, accountId));
  return total;
}

/**
 * Scheduled job: each account in its own transaction; a failure is logged
 * (technical ids only) without stopping the others. Idempotent. Returns how
 * many markers were removed.
 */
export async function purgeExpiredTombstones(
  db: Database,
  now: EpochMicros,
  retentionMillis: number = getServerEnv().SYNC_TOMBSTONE_RETENTION,
): Promise<number> {
  const cutoff = epochMicrosToIso(now - BigInt(retentionMillis) * BigInt(1000));
  const accounts = await db
    .selectDistinct({ accountId: syncTombstoneInApp.accountId })
    .from(syncTombstoneInApp)
    .where(lt(syncTombstoneInApp.createdAt, cutoff))
    .orderBy(asc(syncTombstoneInApp.accountId));
  let purged = 0;
  for (const { accountId } of accounts) {
    try {
      purged += await db.transaction((tx) => purgeAccount(tx, accountId, cutoff));
    } catch (error) {
      console.warn(
        `Falha ao remover as marcações de sincronização vencidas da conta ${accountId}: ${describeErrorForLog(error)}`,
      );
    }
  }
  return purged;
}
