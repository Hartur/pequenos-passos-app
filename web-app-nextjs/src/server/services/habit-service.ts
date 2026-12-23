import "server-only";
import { randomUUID } from "node:crypto";
import { and, asc, count, eq, isNull, sql } from "drizzle-orm";
import { javaTrim, isJavaBlank } from "@/domain/account/text";
import type { HabitFrequency } from "@/domain/habit/habit-frequency";
import {
  daysOfWeekFromMask,
  INVALID_HABIT_SCHEDULE,
  InvalidHabitScheduleError,
  resolveHabitSchedule,
  type HabitSchedule,
} from "@/domain/habit/habit-schedule";
import { isStale } from "@/domain/sync/version-policy";
import type { LocalDate } from "@/domain/time/local-date";
import { localDateAt, parseZoneId, UTC } from "@/domain/time/zone-id";
import type { Database } from "@/server/db/client";
import { isUniqueViolation } from "@/server/db/errors";
import { habitInApp } from "@/server/db/schema";
import { ApiError } from "@/server/http/api-error";
import { toInstantJson } from "@/server/http/instant";
import { epochMicrosToDate, epochMicrosToIso, type EpochMicros } from "@/server/time/micro-instant";
import {
  lockAccountForWrite,
  readAccountState,
  requireActiveHabitChoiceResolved,
  type LockedAccount,
} from "./account-guard";
import type { Executor } from "./account-store";
import { closeCurrentGoalPeriod, openGoalPeriod } from "./habit-goal-history";
import { requireActiveHabitCapacity } from "./plan-limits";
import { clearTombstone, nextChangeSeq, recordTombstone, SyncEntityType, TombstoneReason } from "./sync-sequence";

/** Habit fields of a create or update request, already bound and validated. */
export interface HabitData {
  id: string | null;
  name: string;
  description: string | null;
  category: string | null;
  unit: string | null;
  /** Plain decimal text (`10`, `1.5`), or null. */
  goal: string | null;
  frequency: HabitFrequency | null;
  daysOfWeek: (number | null)[] | null;
  context: string | null;
  /** ISO local time as PostgreSQL prints it (`08:00:00`). */
  preferredTime: string | null;
  startDate: LocalDate | null;
  /** Expected current version; null skips the check, as the web does. */
  version: number | null;
}

/** Body of the habit endpoints, field for field as Spring's `HabitResponse`. */
export interface HabitResponse {
  id: string;
  name: string;
  description: string | null;
  category: string | null;
  unit: string | null;
  goal: number | null;
  frequency: string | null;
  daysOfWeek: number[];
  context: string | null;
  preferredTime: string | null;
  startDate: string;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
  version: number;
}

export type HabitRow = typeof habitInApp.$inferSelect;

export function toHabitResponse(habit: HabitRow): HabitResponse {
  return {
    id: habit.id,
    name: habit.name,
    description: habit.description,
    category: habit.category,
    unit: habit.unit,
    goal: habit.goal === null ? null : Number(habit.goal),
    frequency: habit.frequency,
    daysOfWeek: daysOfWeekFromMask(habit.daysOfWeekMask),
    context: habit.context,
    preferredTime: habit.preferredTime,
    startDate: habit.startDate,
    archivedAt: habit.archivedAt === null ? null : toInstantJson(habit.archivedAt),
    createdAt: toInstantJson(habit.createdAt),
    updatedAt: toInstantJson(habit.updatedAt),
    version: Number(habit.version),
  };
}

export function habitNotFound(): ApiError {
  return new ApiError(404, "HABIT_NOT_FOUND", "O hábito solicitado não foi encontrado.");
}

function habitIdAlreadyExists(): ApiError {
  return new ApiError(409, "HABIT_ID_ALREADY_EXISTS", "Não foi possível criar o hábito com o identificador informado.");
}

function versionConflict(currentVersion: number): ApiError {
  return new ApiError(409, "VERSION_CONFLICT", "O hábito foi alterado em outro lugar. Atualize e tente novamente.", {
    currentVersion,
  });
}

function schedule(data: HabitData): HabitSchedule {
  try {
    return resolveHabitSchedule(data.frequency, data.daysOfWeek);
  } catch (error) {
    if (error instanceof InvalidHabitScheduleError) {
      throw new ApiError(400, INVALID_HABIT_SCHEDULE, error.message);
    }
    throw error;
  }
}

/** Spring's `normalizeNullable`: blank text is stored as null, other text trimmed. */
function normalizeNullable(value: string | null): string | null {
  return value === null || isJavaBlank(value) ? null : javaTrim(value);
}

function sameGoal(first: string | null, second: string | null): boolean {
  return first === null ? second === null : second !== null && Number(first) === Number(second);
}

const visible = (accountId: string, habitId: string) =>
  and(eq(habitInApp.id, habitId), eq(habitInApp.accountId, accountId), isNull(habitInApp.hiddenAt));

/** The account's visible habit; hidden habits and habits of other accounts answer `HABIT_NOT_FOUND`. */
async function findVisibleHabit(db: Executor, accountId: string, habitId: string): Promise<HabitRow> {
  const [habit] = await db.select().from(habitInApp).where(visible(accountId, habitId)).limit(1);
  if (habit === undefined) {
    throw habitNotFound();
  }
  return habit;
}

/** Locks the account's visible habit for the rest of the transaction (after the account lock). */
export async function lockVisibleHabit(tx: Executor, accountId: string, habitId: string): Promise<HabitRow> {
  const [habit] = await tx.select().from(habitInApp).where(visible(accountId, habitId)).limit(1).for("update");
  if (habit === undefined) {
    throw habitNotFound();
  }
  return habit;
}

/** Active habits (not archived, not hidden), the number compared with the plan limit. */
export async function countActiveHabits(db: Executor, accountId: string): Promise<number> {
  const [row] = await db
    .select({ value: count() })
    .from(habitInApp)
    .where(and(eq(habitInApp.accountId, accountId), isNull(habitInApp.archivedAt), isNull(habitInApp.hiddenAt)));
  return Number(row?.value ?? 0);
}

async function lockForHabitWrite(tx: Executor, accountId: string): Promise<LockedAccount> {
  const account = await lockAccountForWrite(tx, accountId);
  requireActiveHabitChoiceResolved(account);
  return account;
}

function clampToNow(moment: EpochMicros, now: EpochMicros): EpochMicros {
  return moment > now ? now : moment;
}

/** Visible habits of the account ordered as Spring does (`archived_at ASC`, nulls last, then creation). */
export async function listHabits(db: Database, accountId: string): Promise<HabitResponse[]> {
  requireActiveHabitChoiceResolved(await readAccountState(db, accountId));
  const habits = await db
    .select()
    .from(habitInApp)
    .where(and(eq(habitInApp.accountId, accountId), isNull(habitInApp.hiddenAt)))
    .orderBy(asc(habitInApp.archivedAt), asc(habitInApp.createdAt));
  return habits.map(toHabitResponse);
}

export async function getHabit(db: Database, accountId: string, habitId: string): Promise<HabitResponse> {
  requireActiveHabitChoiceResolved(await readAccountState(db, accountId));
  return toHabitResponse(await findVisibleHabit(db, accountId, habitId));
}

export interface CreateHabitOptions {
  /** Creates the habit already archived at this moment (sync migration), without the active-habit limit. */
  archivedAt?: EpochMicros | null;
}

/**
 * Creates a habit with the client's id (or a new one). The id must be unused
 * in every account. The active-habit limit is checked under the account lock.
 */
export async function createHabit(
  db: Database,
  accountId: string,
  data: HabitData,
  options: CreateHabitOptions = {},
): Promise<HabitResponse> {
  try {
    return await db.transaction(async (tx) => {
      const account = await lockForHabitWrite(tx, accountId);
      const habitId = data.id ?? randomUUID();
      const [existing] = await tx.select({ id: habitInApp.id }).from(habitInApp).where(eq(habitInApp.id, habitId)).limit(1);
      if (existing !== undefined) {
        throw habitIdAlreadyExists();
      }
      const archivedAt = options.archivedAt == null ? null : clampToNow(options.archivedAt, account.now);
      if (archivedAt === null) {
        requireActiveHabitCapacity(account.plan, await countActiveHabits(tx, accountId));
      }
      const { frequency, daysOfWeekMask } = schedule(data);
      const now = epochMicrosToIso(account.now);
      const startDate =
        data.startDate ?? localDateAt(epochMicrosToDate(account.now), parseZoneId(account.timezone) ?? UTC);
      const changeSeq = await nextChangeSeq(tx, accountId);
      const [habit] = await tx
        .insert(habitInApp)
        .values({
          id: habitId,
          accountId,
          name: javaTrim(data.name),
          description: normalizeNullable(data.description),
          category: normalizeNullable(data.category),
          unit: normalizeNullable(data.unit),
          goal: data.goal,
          frequency,
          daysOfWeekMask,
          context: normalizeNullable(data.context),
          preferredTime: data.preferredTime,
          startDate,
          archivedAt: archivedAt === null ? null : epochMicrosToIso(archivedAt),
          createdAt: now,
          updatedAt: archivedAt === null ? now : epochMicrosToIso(archivedAt),
          version: 1,
          changeSeq,
        })
        .returning();
      await clearTombstone(tx, accountId, SyncEntityType.HABIT, habitId);
      if (habit.goal !== null) {
        await openGoalPeriod(tx, accountId, habitId, habit.goal, habit.unit, habit.createdAt);
      }
      return toHabitResponse(habit);
    });
  } catch (error) {
    // Two requests creating the same id in different accounts: the primary key decides.
    if (isUniqueViolation(error)) {
      throw habitIdAlreadyExists();
    }
    throw error;
  }
}

export interface UpdateHabitOptions {
  /** Also moves the habit to this archived state in the same change (sync); reactivating checks the limit. */
  archived?: boolean | null;
  /** Archiving moment when `archived` is true, up to the current time. */
  archivedAt?: EpochMicros | null;
}

/**
 * Replaces the habit's fields (a null start date keeps the current one),
 * checking the optional version, and keeps the goal history when the goal or
 * the unit changes. Every accepted update is a new version.
 */
export async function updateHabit(
  db: Database,
  accountId: string,
  habitId: string,
  data: HabitData,
  options: UpdateHabitOptions = {},
): Promise<HabitResponse> {
  return db.transaction(async (tx) => {
    const account = await lockForHabitWrite(tx, accountId);
    const habit = await lockVisibleHabit(tx, accountId, habitId);
    if (isStale(data.version, Number(habit.version))) {
      throw versionConflict(Number(habit.version));
    }
    const { frequency, daysOfWeekMask } = schedule(data);
    const reactivating = options.archived === false && habit.archivedAt !== null;
    if (reactivating) {
      requireActiveHabitCapacity(account.plan, await countActiveHabits(tx, accountId));
    }
    let archivedAt = habit.archivedAt;
    let updatedAt = epochMicrosToIso(account.now);
    if (options.archived === true && habit.archivedAt === null) {
      archivedAt = epochMicrosToIso(options.archivedAt == null ? account.now : clampToNow(options.archivedAt, account.now));
      updatedAt = archivedAt;
    } else if (reactivating) {
      archivedAt = null;
    }
    const unit = normalizeNullable(data.unit);
    const changeSeq = await nextChangeSeq(tx, accountId);
    const [updated] = await tx
      .update(habitInApp)
      .set({
        name: javaTrim(data.name),
        description: normalizeNullable(data.description),
        category: normalizeNullable(data.category),
        unit,
        goal: data.goal,
        frequency,
        daysOfWeekMask,
        context: normalizeNullable(data.context),
        preferredTime: data.preferredTime,
        startDate: data.startDate ?? habit.startDate,
        archivedAt,
        updatedAt,
        version: sql`${habitInApp.version} + 1`,
        changeSeq,
      })
      .where(eq(habitInApp.id, habit.id))
      .returning();
    if (!sameGoal(habit.goal, data.goal) || habit.unit !== unit) {
      if (habit.goal !== null) {
        await closeCurrentGoalPeriod(tx, accountId, habit.id, updated.updatedAt);
      }
      if (updated.goal !== null) {
        await openGoalPeriod(tx, accountId, habit.id, updated.goal, updated.unit, updated.updatedAt);
      }
    }
    return toHabitResponse(updated);
  });
}

/** Archives the habit; archiving an archived habit changes nothing and takes no change number. */
export async function archiveHabit(db: Database, accountId: string, habitId: string): Promise<HabitResponse> {
  return db.transaction(async (tx) => {
    const account = await lockForHabitWrite(tx, accountId);
    const habit = await lockVisibleHabit(tx, accountId, habitId);
    if (habit.archivedAt !== null) {
      return toHabitResponse(habit);
    }
    const now = epochMicrosToIso(account.now);
    const changeSeq = await nextChangeSeq(tx, accountId);
    const [updated] = await tx
      .update(habitInApp)
      .set({ archivedAt: now, updatedAt: now, version: sql`${habitInApp.version} + 1`, changeSeq })
      .where(eq(habitInApp.id, habit.id))
      .returning();
    return toHabitResponse(updated);
  });
}

/**
 * Reactivates an archived habit within the active-habit limit. Hidden habits
 * are not found, so they can never be reactivated here.
 */
export async function unarchiveHabit(db: Database, accountId: string, habitId: string): Promise<HabitResponse> {
  return db.transaction(async (tx) => {
    const account = await lockForHabitWrite(tx, accountId);
    const habit = await lockVisibleHabit(tx, accountId, habitId);
    if (habit.archivedAt === null) {
      return toHabitResponse(habit);
    }
    requireActiveHabitCapacity(account.plan, await countActiveHabits(tx, accountId));
    const changeSeq = await nextChangeSeq(tx, accountId);
    const [updated] = await tx
      .update(habitInApp)
      .set({
        archivedAt: null,
        updatedAt: epochMicrosToIso(account.now),
        version: sql`${habitInApp.version} + 1`,
        changeSeq,
      })
      .where(eq(habitInApp.id, habit.id))
      .returning();
    return toHabitResponse(updated);
  });
}

/**
 * Deletes the habit with its logs and goal history (foreign keys cascade) and
 * records a `DELETED` marker for the habit only: its logs are implied.
 */
export async function deleteHabit(db: Database, accountId: string, habitId: string): Promise<void> {
  await db.transaction(async (tx) => {
    await lockForHabitWrite(tx, accountId);
    const habit = await lockVisibleHabit(tx, accountId, habitId);
    await recordTombstone(tx, {
      accountId,
      entityType: SyncEntityType.HABIT,
      entityId: habit.id,
      reason: TombstoneReason.DELETED,
      version: Number(habit.version) + 1,
      changeSeq: await nextChangeSeq(tx, accountId),
    });
    await tx.delete(habitInApp).where(and(eq(habitInApp.id, habit.id), eq(habitInApp.accountId, accountId)));
  });
}

/** Whether the data describes what the habit already is, including the archived state (sync idempotency). */
export function hasSameHabitContent(habit: HabitRow, data: HabitData, archived: boolean): boolean {
  const { frequency, daysOfWeekMask } = schedule(data);
  return (
    habit.name === javaTrim(data.name) &&
    habit.description === normalizeNullable(data.description) &&
    habit.category === normalizeNullable(data.category) &&
    habit.unit === normalizeNullable(data.unit) &&
    sameGoal(habit.goal, data.goal) &&
    habit.frequency === frequency &&
    habit.daysOfWeekMask === daysOfWeekMask &&
    habit.context === normalizeNullable(data.context) &&
    habit.preferredTime === data.preferredTime &&
    (data.startDate === null || data.startDate === habit.startDate) &&
    (habit.archivedAt !== null) === archived
  );
}
