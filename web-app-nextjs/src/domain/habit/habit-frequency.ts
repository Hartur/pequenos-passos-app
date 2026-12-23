/** How often a habit is planned, with the same values the API and the database use. */
export const HabitFrequency = {
  DAILY: "DAILY",
  SELECTED_DAYS: "SELECTED_DAYS",
} as const;

export type HabitFrequency = (typeof HabitFrequency)[keyof typeof HabitFrequency];

export const HABIT_FREQUENCIES: readonly HabitFrequency[] = Object.freeze(Object.values(HabitFrequency));
