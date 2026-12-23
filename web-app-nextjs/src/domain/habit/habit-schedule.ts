import { HabitFrequency } from "./habit-frequency";

/** Problem Details `code` the API returns for invalid days of the week. */
export const INVALID_HABIT_SCHEDULE = "INVALID_HABIT_SCHEDULE";

/** Bit mask with every day of the week (bit 0 is Monday, bit 6 is Sunday). */
export const ALL_DAYS_MASK = 0b1111111;

/** Thrown for invalid days of the week; the message is the Problem Details `detail`. */
export class InvalidHabitScheduleError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "InvalidHabitScheduleError";
  }
}

export interface HabitSchedule {
  readonly frequency: HabitFrequency;
  readonly daysOfWeekMask: number;
}

/**
 * Resolves the frequency (daily when absent) and the days of the week, from 1
 * (Monday) to 7 (Sunday), each at most once. Daily habits are planned for
 * every day whatever days are sent; other frequencies need at least one day.
 */
export function resolveHabitSchedule(
  frequency: HabitFrequency | null | undefined,
  daysOfWeek: readonly (number | null)[] | null | undefined,
): HabitSchedule {
  const resolvedFrequency = frequency ?? HabitFrequency.DAILY;
  let mask = 0;
  for (const day of daysOfWeek ?? []) {
    if (day === null || !Number.isInteger(day) || day < 1 || day > 7) {
      throw new InvalidHabitScheduleError("Os dias da semana devem usar números de 1 (segunda-feira) a 7 (domingo).");
    }
    const bit = 1 << (day - 1);
    if ((mask & bit) !== 0) {
      throw new InvalidHabitScheduleError("Cada dia da semana pode ser informado apenas uma vez.");
    }
    mask |= bit;
  }
  if (resolvedFrequency === HabitFrequency.DAILY) {
    return { frequency: resolvedFrequency, daysOfWeekMask: ALL_DAYS_MASK };
  }
  if (mask === 0) {
    throw new InvalidHabitScheduleError("Informe ao menos um dia para a frequência escolhida.");
  }
  return { frequency: resolvedFrequency, daysOfWeekMask: mask };
}

/** The days of the week in a mask, from 1 (Monday) to 7 (Sunday). */
export function daysOfWeekFromMask(mask: number): number[] {
  const days: number[] = [];
  for (let day = 1; day <= 7; day++) {
    if ((mask & (1 << (day - 1))) !== 0) days.push(day);
  }
  return days;
}
