/** Where a habit log was declared, with the same values the API and the database use. */
export const HabitLogSource = {
  WEB: "WEB",
  ANDROID: "ANDROID",
  NOTIFICATION: "NOTIFICATION",
} as const;

export type HabitLogSource = (typeof HabitLogSource)[keyof typeof HabitLogSource];

export const HABIT_LOG_SOURCES: readonly HabitLogSource[] = Object.freeze(Object.values(HabitLogSource));
