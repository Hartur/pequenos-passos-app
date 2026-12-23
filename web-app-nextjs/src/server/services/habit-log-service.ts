import "server-only";
import { and, asc, between, count, eq, isNull, ne, sql } from "drizzle-orm";
import { isJavaBlank, javaTrim } from "@/domain/account/text";
import {
  InvalidHabitLogDateError,
  LOG_DATE_TOO_FAR_IN_FUTURE,
  requireAllowedActivityDate,
} from "@/domain/habit-log/habit-log-policy";
import { HabitLogSource } from "@/domain/habit-log/habit-log-source";
import type { HabitLogStatus } from "@/domain/habit-log/habit-log-status";
import { isStale } from "@/domain/sync/version-policy";
import { isAfter, type LocalDate } from "@/domain/time/local-date";
import { INVALID_TIMEZONE, parseZoneId, type ZoneId } from "@/domain/time/zone-id";
import type { Database } from "@/server/db/client";
import { isUniqueViolation } from "@/server/db/errors";
import { habitInApp, habitLogInApp } from "@/server/db/schema";
import { ApiError } from "@/server/http/api-error";
import { toInstantJson } from "@/server/http/instant";
import {
  dbTimestampToMicros,
  epochMicrosToDate,
  epochMicrosToIso,
  type EpochMicros,
} from "@/server/time/micro-instant";
import { lockAccountForWrite, readAccountState, requireActiveHabitChoiceResolved } from "./account-guard";
import type { Executor } from "./account-store";
import { habitNotFound, lockVisibleHabit } from "./habit-service";
import { requireDailyLogCapacity } from "./plan-limits";
import { clearTombstone, nextChangeSeq, recordTombstone, SyncEntityType, TombstoneReason } from "./sync-sequence";

/** Log fields of a `PUT`, already bound and validated. */
export interface LogData {
  date: LocalDate;
  /** Zone of the client; null or blank means the account's zone. */
  timezone: string | null;
  status: HabitLogStatus;
  /** Plain decimal text, or null. */
  quantity: string | null;
  durationMinutes: number | null;
  observation: string | null;
  /** Origin of a new log (WEB when absent); ignored when correcting. */
  source: HabitLogSource | null;
  occurredAt: EpochMicros | null;
  /** Declaration moment of a new log (offline queue), never later than now; ignored when correcting. */
  declaredAt: EpochMicros | null;
  version: number | null;
}

/** Body of the log endpoints, field for field as Spring's `LogResponse`. */
export interface LogResponse {
  id: string;
  habitId: string;
  date: string;
  status: string;
  quantity: number | null;
  durationMinutes: number | null;
  observation: string | null;
  source: string;
  declaredAt: string;
  occurredAt: string | null;
  createdAt: string;
  updatedAt: string;
  version: number;
}

export type LogRow = typeof habitLogInApp.$inferSelect;

export function toLogResponse(log: LogRow): LogResponse {
  return {
    id: log.id,
    habitId: log.habitId,
    date: log.recordDate,
    status: log.status,
    quantity: log.quantity === null ? null : Number(log.quantity),
    durationMinutes: log.durationMinutes,
    observation: log.observation,
    source: log.source,
    declaredAt: toInstantJson(log.declaredAt),
    occurredAt: log.occurredAt === null ? null : toInstantJson(log.occurredAt),
    createdAt: toInstantJson(log.createdAt),
    updatedAt: toInstantJson(log.updatedAt),
    version: Number(log.version),
  };
}

function invalidDateRange(): ApiError {
  return new ApiError(400, "INVALID_DATE_RANGE", "O início do período deve anteceder o fim.");
}

function logNotFound(): ApiError {
  return new ApiError(404, "HABIT_LOG_NOT_FOUND", "O registro solicitado não foi encontrado.");
}

function logIdConflict(): ApiError {
  return new ApiError(409, "HABIT_LOG_ID_ALREADY_EXISTS", "O identificador do registro já está em uso.");
}

function habitArchived(): ApiError {
  return new ApiError(409, "HABIT_ARCHIVED", "Não é possível registrar um hábito arquivado.");
}

function normalizeObservation(observation: string | null): string | null {
  return observation === null || isJavaBlank(observation) ? null : javaTrim(observation);
}

function resolveZone(requested: string | null, accountTimezone: string): ZoneId {
  const zone = parseZoneId(requested === null || isJavaBlank(requested) ? accountTimezone : requested);
  if (zone === null) {
    throw new ApiError(400, INVALID_TIMEZONE, "O fuso horário informado é inválido.");
  }
  return zone;
}

/** Logs of the account's visible habit in the period, by date and declaration. */
export async function listLogs(
  db: Database,
  accountId: string,
  habitId: string,
  from: LocalDate,
  to: LocalDate,
): Promise<LogResponse[]> {
  if (isAfter(from, to)) {
    throw invalidDateRange();
  }
  requireActiveHabitChoiceResolved(await readAccountState(db, accountId));
  const [habit] = await db
    .select({ id: habitInApp.id })
    .from(habitInApp)
    .where(and(eq(habitInApp.id, habitId), eq(habitInApp.accountId, accountId), isNull(habitInApp.hiddenAt)))
    .limit(1);
  if (habit === undefined) {
    throw habitNotFound();
  }
  const rows = await db
    .select()
    .from(habitLogInApp)
    .where(
      and(
        eq(habitLogInApp.accountId, accountId),
        eq(habitLogInApp.habitId, habitId),
        between(habitLogInApp.recordDate, from, to),
      ),
    )
    .orderBy(asc(habitLogInApp.recordDate), asc(habitLogInApp.createdAt));
  return rows.map(toLogResponse);
}

async function countLogsOfDay(
  tx: Executor,
  accountId: string,
  habitId: string,
  date: LocalDate,
  excludedLogId?: string,
): Promise<number> {
  const [row] = await tx
    .select({ value: count() })
    .from(habitLogInApp)
    .where(
      and(
        eq(habitLogInApp.accountId, accountId),
        eq(habitLogInApp.habitId, habitId),
        eq(habitLogInApp.recordDate, date),
        excludedLogId === undefined ? undefined : ne(habitLogInApp.id, excludedLogId),
      ),
    );
  return Number(row?.value ?? 0);
}

export interface UpsertResult {
  log: LogResponse;
  created: boolean;
}

/**
 * Creates the log with the client's id or corrects it, so repeated clicks,
 * repeated notification taps and offline resends end in the same log.
 *
 * - The account and the habit are locked first; the date must be at most one
 *   day ahead of "today" in the client's zone (capped at UTC+14).
 * - A correction checks the optional version and the daily limit only when
 *   the date moves; it keeps `source`, `declaredAt` and `createdAt`.
 * - A creation needs an id unused in every account, is refused on an
 *   archived habit unless declared up to the archiving moment, and counts in
 *   the daily limit. It removes a marker left by a deletion of the same id.
 */
export async function upsertLog(
  db: Database,
  accountId: string,
  habitId: string,
  logId: string,
  data: LogData,
): Promise<UpsertResult> {
  try {
    return await db.transaction(async (tx) => {
      const account = await lockAccountForWrite(tx, accountId);
      requireActiveHabitChoiceResolved(account);
      const habit = await lockVisibleHabit(tx, accountId, habitId);
      const zone = resolveZone(data.timezone, account.timezone);
      const now = account.now;
      try {
        requireAllowedActivityDate(data.date, epochMicrosToDate(now), zone);
      } catch (error) {
        if (error instanceof InvalidHabitLogDateError) {
          throw new ApiError(400, LOG_DATE_TOO_FAR_IN_FUTURE, error.message);
        }
        throw error;
      }

      const [existing] = await tx
        .select()
        .from(habitLogInApp)
        .where(and(eq(habitLogInApp.id, logId), eq(habitLogInApp.accountId, accountId), eq(habitLogInApp.habitId, habitId)))
        .limit(1);
      const fields = {
        recordDate: data.date,
        status: data.status,
        quantity: data.quantity,
        durationMinutes: data.durationMinutes,
        observation: normalizeObservation(data.observation),
        occurredAt: data.occurredAt === null ? null : epochMicrosToIso(data.occurredAt),
      };

      if (existing !== undefined) {
        // Archived habits stay readable and their existing logs may be corrected.
        if (isStale(data.version, Number(existing.version))) {
          throw new ApiError(409, "VERSION_CONFLICT", "O registro foi alterado em outro lugar. Atualize e tente novamente.", {
            currentVersion: Number(existing.version),
          });
        }
        if (existing.recordDate !== data.date) {
          requireDailyLogCapacity(account.plan, await countLogsOfDay(tx, accountId, habitId, data.date, logId));
        }
        const changeSeq = await nextChangeSeq(tx, accountId);
        const [updated] = await tx
          .update(habitLogInApp)
          .set({ ...fields, updatedAt: epochMicrosToIso(now), version: sql`${habitLogInApp.version} + 1`, changeSeq })
          .where(eq(habitLogInApp.id, logId))
          .returning();
        return { log: toLogResponse(updated), created: false };
      }

      const [taken] = await tx.select({ id: habitLogInApp.id }).from(habitLogInApp).where(eq(habitLogInApp.id, logId)).limit(1);
      if (taken !== undefined) {
        throw logIdConflict();
      }
      // The declaration moment comes from the client (offline queue) but is never later than now.
      const declaredAt = data.declaredAt === null || data.declaredAt > now ? now : data.declaredAt;
      if (habit.archivedAt !== null && declaredAt > dbTimestampToMicros(habit.archivedAt)) {
        throw habitArchived();
      }
      requireDailyLogCapacity(account.plan, await countLogsOfDay(tx, accountId, habitId, data.date));
      const declaredAtText = epochMicrosToIso(declaredAt);
      const changeSeq = await nextChangeSeq(tx, accountId);
      const [created] = await tx
        .insert(habitLogInApp)
        .values({
          id: logId,
          habitId,
          accountId,
          ...fields,
          source: data.source ?? HabitLogSource.WEB,
          declaredAt: declaredAtText,
          createdAt: declaredAtText,
          updatedAt: declaredAtText,
          version: 1,
          changeSeq,
        })
        .returning();
      await clearTombstone(tx, accountId, SyncEntityType.HABIT_LOG, logId);
      return { log: toLogResponse(created), created: true };
    });
  } catch (error) {
    if (isUniqueViolation(error)) {
      throw logIdConflict();
    }
    throw error;
  }
}

/** Deletes the log, freeing its place in the day, and records a `DELETED` marker. */
export async function deleteLog(db: Database, accountId: string, habitId: string, logId: string): Promise<void> {
  await db.transaction(async (tx) => {
    const account = await lockAccountForWrite(tx, accountId);
    requireActiveHabitChoiceResolved(account);
    await lockVisibleHabit(tx, accountId, habitId);
    const [log] = await tx
      .select({ id: habitLogInApp.id, version: habitLogInApp.version })
      .from(habitLogInApp)
      .where(and(eq(habitLogInApp.id, logId), eq(habitLogInApp.accountId, accountId), eq(habitLogInApp.habitId, habitId)))
      .limit(1);
    if (log === undefined) {
      throw logNotFound();
    }
    await recordTombstone(tx, {
      accountId,
      entityType: SyncEntityType.HABIT_LOG,
      entityId: logId,
      reason: TombstoneReason.DELETED,
      version: Number(log.version) + 1,
      changeSeq: await nextChangeSeq(tx, accountId),
    });
    await tx.delete(habitLogInApp).where(and(eq(habitLogInApp.id, logId), eq(habitLogInApp.accountId, accountId)));
  });
}

/** Whether the data describes what the log already is; `declaredAt`, `timezone` and `source` are not compared. */
export function hasSameLogContent(log: LogRow, data: LogData): boolean {
  return (
    log.recordDate === data.date &&
    log.status === data.status &&
    (log.quantity === null ? data.quantity === null : data.quantity !== null && Number(log.quantity) === Number(data.quantity)) &&
    log.durationMinutes === data.durationMinutes &&
    log.observation === normalizeObservation(data.observation) &&
    (log.occurredAt === null ? data.occurredAt === null : data.occurredAt === dbTimestampToMicros(log.occurredAt))
  );
}
