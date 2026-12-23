import "server-only";
import { and, asc, between, eq, isNull } from "drizzle-orm";
import { daysOfWeekFromMask } from "@/domain/habit/habit-schedule";
import { isAfter, plusDays, toEpochDay, type LocalDate } from "@/domain/time/local-date";
import type { Database } from "@/server/db/client";
import { habitInApp, habitLogInApp } from "@/server/db/schema";
import { ApiError } from "@/server/http/api-error";
import { readAccountState, requireActiveHabitChoiceResolved } from "./account-guard";

const MAX_REPORT_DAYS = 366;

export type DailyStatus = "DONE" | "PARTIALLY_DONE" | "NOT_DONE" | "NO_RECORD";

/** Body of `GET /reports/daily`, as Spring's `DailyReport`. */
export interface DailyReport {
  from: LocalDate;
  to: LocalDate;
  habits: {
    id: string;
    name: string;
    frequency: string | null;
    daysOfWeek: number[];
    archived: boolean;
    /** Every day of the period; statuses in declaration order (several on premium), or only `NO_RECORD`. */
    days: { date: LocalDate; statuses: DailyStatus[] }[];
  }[];
}

/**
 * The simple report: each visible habit (hidden ones excluded) with the
 * statuses of each day of the period, at most 366 days. A day without logs is
 * `NO_RECORD`, never a failure.
 */
export async function getDailyReport(db: Database, accountId: string, from: LocalDate, to: LocalDate): Promise<DailyReport> {
  if (isAfter(from, to)) {
    throw new ApiError(
      400,
      "INVALID_DATE_RANGE",
      "Informe um período válido, com a data inicial anterior ou igual à data final.",
    );
  }
  if (toEpochDay(to) - toEpochDay(from) + 1 > MAX_REPORT_DAYS) {
    throw new ApiError(400, "REPORT_PERIOD_TOO_LARGE", "O relatório pode abranger no máximo 366 dias.");
  }
  requireActiveHabitChoiceResolved(await readAccountState(db, accountId));

  const logs = await db
    .select({ habitId: habitLogInApp.habitId, date: habitLogInApp.recordDate, status: habitLogInApp.status })
    .from(habitLogInApp)
    .innerJoin(habitInApp, and(eq(habitInApp.id, habitLogInApp.habitId), eq(habitInApp.accountId, habitLogInApp.accountId)))
    .where(and(eq(habitLogInApp.accountId, accountId), between(habitLogInApp.recordDate, from, to), isNull(habitInApp.hiddenAt)))
    .orderBy(asc(habitLogInApp.habitId), asc(habitLogInApp.recordDate), asc(habitLogInApp.declaredAt), asc(habitLogInApp.id));
  const statuses = new Map<string, DailyStatus[]>();
  for (const log of logs) {
    const key = `${log.habitId}|${log.date}`;
    const day = statuses.get(key) ?? [];
    day.push(log.status as DailyStatus);
    statuses.set(key, day);
  }

  const habits = await db
    .select({
      id: habitInApp.id,
      name: habitInApp.name,
      frequency: habitInApp.frequency,
      daysOfWeekMask: habitInApp.daysOfWeekMask,
      archivedAt: habitInApp.archivedAt,
    })
    .from(habitInApp)
    .where(and(eq(habitInApp.accountId, accountId), isNull(habitInApp.hiddenAt)))
    .orderBy(asc(habitInApp.archivedAt), asc(habitInApp.createdAt));

  return {
    from,
    to,
    habits: habits.map((habit) => {
      const days: DailyReport["habits"][number]["days"] = [];
      for (let date = from; !isAfter(date, to); date = plusDays(date, 1)) {
        days.push({ date, statuses: statuses.get(`${habit.id}|${date}`) ?? ["NO_RECORD"] });
      }
      return {
        id: habit.id,
        name: habit.name,
        frequency: habit.frequency,
        daysOfWeek: daysOfWeekFromMask(habit.daysOfWeekMask),
        archived: habit.archivedAt !== null,
        days,
      };
    }),
  };
}
