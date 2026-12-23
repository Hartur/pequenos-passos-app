/** Outcome declared in a habit log, with the same values the API and the database use. */
export const HabitLogStatus = {
  DONE: "DONE",
  PARTIALLY_DONE: "PARTIALLY_DONE",
  NOT_DONE: "NOT_DONE",
} as const;

export type HabitLogStatus = (typeof HabitLogStatus)[keyof typeof HabitLogStatus];

export const HABIT_LOG_STATUSES: readonly HabitLogStatus[] = Object.freeze(Object.values(HabitLogStatus));
