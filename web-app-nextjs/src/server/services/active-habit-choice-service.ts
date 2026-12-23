import "server-only";
import { and, asc, desc, eq, isNull, max } from "drizzle-orm";
import type { Database } from "@/server/db/client";
import { habitInApp, habitLogInApp } from "@/server/db/schema";
import { ApiError } from "@/server/http/api-error";
import { toInstantJson } from "@/server/http/instant";
import { lockAccountForWrite, readAccountState } from "./account-guard";
import type { Executor } from "./account-store";
import { keepOnlyHabit, updateAccountPlan } from "./plan-downgrade";

/**
 * Choice of the habit that stays active after premium ends (API
 * specification, section 7), ported from Spring's `SubscriptionService`.
 */

export interface ActiveHabitCandidate {
  id: string;
  name: string;
  category: string | null;
  lastLogDate: string | null;
  removalScheduledAt: string | null;
}

/** Body of `GET /me/active-habit`, as Spring's `ActiveHabitChoiceResponse`. */
export interface ActiveHabitChoiceResponse {
  pending: boolean;
  removalAt: string | null;
  candidates: ActiveHabitCandidate[];
}

/**
 * Habits that were active (not archived, not hidden), most recently logged
 * first, as Spring's JPQL: `max(record_date) DESC` puts habits without logs
 * first in PostgreSQL, then by name.
 */
async function findCandidates(db: Executor, accountId: string): Promise<ActiveHabitCandidate[]> {
  const lastLogDate = max(habitLogInApp.recordDate);
  const rows = await db
    .select({
      id: habitInApp.id,
      name: habitInApp.name,
      category: habitInApp.category,
      lastLogDate,
      removalScheduledAt: habitInApp.removalScheduledAt,
    })
    .from(habitInApp)
    .leftJoin(habitLogInApp, eq(habitLogInApp.habitId, habitInApp.id))
    .where(and(eq(habitInApp.accountId, accountId), isNull(habitInApp.hiddenAt), isNull(habitInApp.archivedAt)))
    .groupBy(habitInApp.id, habitInApp.name, habitInApp.category, habitInApp.removalScheduledAt)
    .orderBy(desc(lastLogDate), asc(habitInApp.name));
  return rows.map((row) => ({
    id: row.id,
    name: row.name,
    category: row.category,
    lastLogDate: row.lastLogDate,
    removalScheduledAt: row.removalScheduledAt === null ? null : toInstantJson(row.removalScheduledAt),
  }));
}

export async function getActiveHabitChoice(db: Database, accountId: string): Promise<ActiveHabitChoiceResponse> {
  const account = await readAccountState(db, accountId);
  if (!account.activeHabitChoicePending) {
    return { pending: false, removalAt: null, candidates: [] };
  }
  const candidates = await findCandidates(db, accountId);
  const removalAt = candidates.find((candidate) => candidate.removalScheduledAt !== null)?.removalScheduledAt ?? null;
  return { pending: true, removalAt, candidates };
}

/**
 * Records the choice, once per plan change: keeps the chosen habit active
 * without a removal date, hides every other habit (`HIDDEN` markers, removal
 * date kept) and ends the pending choice.
 */
export async function chooseActiveHabit(db: Database, accountId: string, habitId: string): Promise<void> {
  await db.transaction(async (tx) => {
    const account = await lockAccountForWrite(tx, accountId);
    if (!account.activeHabitChoicePending) {
      throw new ApiError(409, "ACTIVE_HABIT_ALREADY_CHOSEN", "A escolha do hábito já foi concluída.");
    }
    const [selected] = await tx
      .select({ id: habitInApp.id })
      .from(habitInApp)
      .where(
        and(
          eq(habitInApp.id, habitId),
          eq(habitInApp.accountId, accountId),
          isNull(habitInApp.archivedAt),
          isNull(habitInApp.hiddenAt),
        ),
      )
      .limit(1);
    if (selected === undefined) {
      throw new ApiError(404, "HABIT_NOT_FOUND", "O hábito escolhido não foi encontrado.");
    }
    await keepOnlyHabit(tx, accountId, selected.id, account.now);
    await updateAccountPlan(tx, accountId, account.now, { activeHabitChoicePending: false });
  });
}
