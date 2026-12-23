import "server-only";
import { randomUUID } from "node:crypto";
import { and, asc, eq, gt, lte, ne, sql } from "drizzle-orm";
import { getDb, type Database } from "@/server/db/client";
import { dataExportRequestInApp } from "@/server/db/schema";
import { getServerEnv } from "@/server/env";
import { ApiError } from "@/server/http/api-error";
import { toInstantJson } from "@/server/http/instant";
import { dbTimestampToMicros, epochMicrosToIso, epochMicrosToJson } from "@/server/time/micro-instant";
import { lockAccountForWrite } from "./account-guard";
import type { Executor } from "./account-store";
import { buildDataExportZip } from "./data-export-zip";

/**
 * LGPD data export (API specification, section 9), as Spring's
 * `DataExportService`, `DataExportGenerationService` and `DataExportWorker`.
 *
 * Without background threads, the request answers `202` and the route runs
 * `runDataExportGeneration` in Next's `after()`. A generation that is lost
 * (instance stopped before `after()` ran) is recovered by the maintenance
 * cron (`recoverStaleExports`) and by the status endpoint, which schedules
 * `recoverDataExport` for its own stale request.
 */

export type DataExportStatus = "PENDING" | "READY" | "FAILED";

export interface DataExportResponse {
  id: string;
  status: DataExportStatus;
  createdAt: string;
  expiresAt: string;
  downloadPath: string | null;
}

export interface DataExportDownload {
  bytes: Uint8Array;
  requestId: string;
}

const MICROS_PER_MILLI = BigInt(1000);
const REQUEST_INTERVAL_MICROS = BigInt(24 * 3600) * BigInt(1_000_000);
const FILE_LIFETIME_MICROS = BigInt(7 * 24 * 3600) * BigInt(1_000_000);
const RECOVERY_BATCH_SIZE = 20;

const table = dataExportRequestInApp;

function rateLimited(): ApiError {
  return new ApiError(429, "DATA_EXPORT_RATE_LIMITED", "Uma solicitação de dados poderá ser feita novamente após 24 horas.");
}

function notFound(): ApiError {
  return new ApiError(404, "DATA_EXPORT_NOT_FOUND", "A solicitação de dados não foi encontrada.");
}

function expired(): ApiError {
  return new ApiError(410, "DATA_EXPORT_EXPIRED", "O prazo para baixar este arquivo expirou.");
}

function toResponse(row: { id: string; status: string; createdAt: string; expiresAt: string }): DataExportResponse {
  const status = row.status as DataExportStatus;
  return {
    id: row.id,
    status,
    createdAt: toInstantJson(row.createdAt),
    expiresAt: toInstantJson(row.expiresAt),
    downloadPath: status === "READY" ? `/api/v1/me/data-requests/${row.id}/download` : null,
  };
}

/**
 * Registers a request. The account row lock serializes concurrent requests,
 * so the one-per-24-hours limit holds; failed requests do not count, so the
 * person can try again. The caller schedules the generation after the commit.
 */
export async function requestDataExport(db: Database, accountId: string): Promise<DataExportResponse> {
  return db.transaction(async (tx) => {
    const { now } = await lockAccountForWrite(tx, accountId);
    const [recent] = await tx
      .select({ id: table.id })
      .from(table)
      .where(
        and(
          eq(table.accountId, accountId),
          ne(table.status, "FAILED"),
          gt(table.createdAt, epochMicrosToIso(now - REQUEST_INTERVAL_MICROS)),
        ),
      )
      .limit(1);
    if (recent !== undefined) {
      throw rateLimited();
    }
    const id = randomUUID();
    const expiresAt = now + FILE_LIFETIME_MICROS;
    await tx.insert(table).values({
      id,
      accountId,
      status: "PENDING",
      createdAt: epochMicrosToIso(now),
      expiresAt: epochMicrosToIso(expiresAt),
    });
    return { id, status: "PENDING", createdAt: epochMicrosToJson(now), expiresAt: epochMicrosToJson(expiresAt), downloadPath: null };
  });
}

export interface DataExportStatusResult {
  response: DataExportResponse;
  /** The request is still pending after the recovery delay: its generation was probably lost. */
  stale: boolean;
}

/** Status of a request of the account; expired requests answer `410`. */
export async function getDataExport(db: Executor, accountId: string, requestId: string): Promise<DataExportStatusResult> {
  const [row] = await db
    .select({
      id: table.id,
      status: table.status,
      createdAt: table.createdAt,
      expiresAt: table.expiresAt,
      available: sql<boolean>`${table.expiresAt} > clock_timestamp()`,
    })
    .from(table)
    .where(and(eq(table.id, requestId), eq(table.accountId, accountId)))
    .limit(1);
  if (row === undefined) {
    throw notFound();
  }
  if (!row.available) {
    throw expired();
  }
  const staleBefore = nowMicros(new Date()) - millisToMicros(getServerEnv().DATA_EXPORT_RECOVERY_STALE_AFTER);
  const stale = row.status === "PENDING" && dbTimestampToMicros(row.createdAt) <= staleBefore;
  return { response: toResponse(row), stale };
}

/** The file of a ready request of the account. */
export async function downloadDataExport(db: Executor, accountId: string, requestId: string): Promise<DataExportDownload> {
  const [row] = await db
    .select({
      id: table.id,
      status: table.status,
      fileBytes: table.fileBytes,
      available: sql<boolean>`${table.expiresAt} > clock_timestamp()`,
    })
    .from(table)
    .where(and(eq(table.id, requestId), eq(table.accountId, accountId)))
    .limit(1);
  if (row === undefined) {
    throw notFound();
  }
  if (!row.available) {
    throw expired();
  }
  if (row.status === "PENDING") {
    throw new ApiError(409, "DATA_EXPORT_NOT_READY", "O arquivo ainda está sendo preparado.");
  }
  if (row.status === "FAILED" || row.fileBytes === null) {
    throw new ApiError(409, "DATA_EXPORT_FAILED", "Não foi possível preparar o arquivo de dados.");
  }
  return { bytes: new Uint8Array(row.fileBytes), requestId: row.id };
}

/**
 * Reserves the request with `FOR UPDATE SKIP LOCKED`, only while it is still
 * pending, unexpired and not reserved by another execution. The lock lasts
 * until the transaction ends; a failure rolls back and leaves it pending.
 *
 * @returns `true` when the file was generated by this call
 */
export async function generateDataExport(db: Database, requestId: string, accountId: string): Promise<boolean> {
  return db.transaction(async (tx) => {
    const [row] = await tx
      .select({ id: table.id, available: sql<boolean>`${table.expiresAt} > clock_timestamp()` })
      .from(table)
      .where(and(eq(table.id, requestId), eq(table.accountId, accountId), eq(table.status, "PENDING")))
      .for("update", { skipLocked: true });
    if (row === undefined || !row.available) {
      return false;
    }
    const bytes = await buildDataExportZip(tx, accountId);
    await tx
      .update(table)
      .set({ status: "READY", fileBytes: Buffer.from(bytes.buffer, bytes.byteOffset, bytes.byteLength) })
      .where(eq(table.id, requestId));
    return true;
  });
}

/**
 * Marks as failed the request that is still pending and not reserved by another execution.
 *
 * @returns `true` when the request was marked failed by this call
 */
export async function markDataExportFailed(db: Database, requestId: string, accountId: string): Promise<boolean> {
  return db.transaction(async (tx) => {
    const [row] = await tx
      .select({ id: table.id })
      .from(table)
      .where(and(eq(table.id, requestId), eq(table.accountId, accountId), eq(table.status, "PENDING")))
      .for("update", { skipLocked: true });
    if (row === undefined) {
      return false;
    }
    await tx.update(table).set({ status: "FAILED", fileBytes: null }).where(eq(table.id, requestId));
    return true;
  });
}

/**
 * Generates the file and marks the request failed if generation throws. Never
 * throws: it runs after the response. Logs carry only the request id and the
 * error type, never account data.
 *
 * @returns `true` when the file was generated by this call
 */
export async function runDataExportGeneration(db: Database, requestId: string, accountId: string): Promise<boolean> {
  try {
    return await generateDataExport(db, requestId, accountId);
  } catch (error) {
    console.warn(`Falha ao gerar exportação de dados requestId=${requestId} errorType=${errorType(error)}`);
    try {
      await markDataExportFailed(db, requestId, accountId);
    } catch (markError) {
      console.warn(`Falha ao marcar exportação de dados como falha requestId=${requestId} errorType=${errorType(markError)}`);
    }
    return false;
  }
}

interface PendingExport {
  id: string;
  accountId: string;
  createdAt: string;
}

export interface RecoveryResult {
  /** Stale requests generated again by this run. */
  regenerated: number;
  /** Requests pending for longer than the fail-after delay, now marked failed. */
  failed: number;
}

async function recoverOne(db: Database, request: PendingExport, failBefore: bigint, result: RecoveryResult): Promise<void> {
  if (dbTimestampToMicros(request.createdAt) <= failBefore) {
    if (await markDataExportFailed(db, request.id, request.accountId)) {
      result.failed++;
      console.warn(`Exportação de dados pendente por tempo excessivo marcada como falha requestId=${request.id}`);
    }
  } else {
    if (await runDataExportGeneration(db, request.id, request.accountId)) {
      result.regenerated++;
    }
  }
}

/**
 * Maintenance job, as Spring's `DataExportWorker.recoverStale`: generates
 * again the requests pending for longer than DATA_EXPORT_RECOVERY_STALE_AFTER
 * (generation lost) and marks failed those pending for longer than
 * DATA_EXPORT_RECOVERY_FAIL_AFTER. Handles at most 20 requests per run, the
 * oldest first.
 */
export async function recoverStaleExports(now: Date = new Date(), db: Database = getDb()): Promise<RecoveryResult> {
  const env = getServerEnv();
  const current = nowMicros(now);
  const staleBefore = current - millisToMicros(env.DATA_EXPORT_RECOVERY_STALE_AFTER);
  const failBefore = current - millisToMicros(env.DATA_EXPORT_RECOVERY_FAIL_AFTER);
  const stale = await db
    .select({ id: table.id, accountId: table.accountId, createdAt: table.createdAt })
    .from(table)
    .where(
      and(
        eq(table.status, "PENDING"),
        lte(table.createdAt, epochMicrosToIso(staleBefore)),
        gt(table.expiresAt, epochMicrosToIso(current)),
      ),
    )
    .orderBy(asc(table.createdAt))
    .limit(RECOVERY_BATCH_SIZE);
  const result: RecoveryResult = { regenerated: 0, failed: 0 };
  for (const request of stale) {
    await recoverOne(db, request, failBefore, result);
  }
  return result;
}

/**
 * Recovery of one stale request of the account, scheduled by the status
 * endpoint so a lost generation does not wait for the daily cron. Never throws.
 */
export async function recoverDataExport(db: Database, accountId: string, requestId: string, now: Date = new Date()): Promise<void> {
  try {
    const env = getServerEnv();
    const current = nowMicros(now);
    const [request] = await db
      .select({ id: table.id, accountId: table.accountId, createdAt: table.createdAt })
      .from(table)
      .where(
        and(
          eq(table.id, requestId),
          eq(table.accountId, accountId),
          eq(table.status, "PENDING"),
          lte(table.createdAt, epochMicrosToIso(current - millisToMicros(env.DATA_EXPORT_RECOVERY_STALE_AFTER))),
          gt(table.expiresAt, epochMicrosToIso(current)),
        ),
      )
      .limit(1);
    if (request !== undefined) {
      await recoverOne(db, request, current - millisToMicros(env.DATA_EXPORT_RECOVERY_FAIL_AFTER), {
        regenerated: 0,
        failed: 0,
      });
    }
  } catch (error) {
    console.warn(`Falha ao recuperar exportação de dados requestId=${requestId} errorType=${errorType(error)}`);
  }
}

/**
 * Maintenance job, as Spring's `DataExportService.removeExpired`: deletes the
 * expired requests and their stored files.
 *
 * @returns how many requests were deleted
 */
export async function cleanupExpiredExports(now: Date = new Date(), db: Database = getDb()): Promise<number> {
  const deleted = await db
    .delete(table)
    .where(lte(table.expiresAt, epochMicrosToIso(nowMicros(now))))
    .returning({ id: table.id });
  return deleted.length;
}

function nowMicros(now: Date): bigint {
  return BigInt(now.getTime()) * MICROS_PER_MILLI;
}

function millisToMicros(millis: number): bigint {
  return BigInt(millis) * MICROS_PER_MILLI;
}

function errorType(error: unknown): string {
  return error instanceof Error ? error.constructor.name : typeof error;
}
