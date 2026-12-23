import { describe, expect, it } from "vitest";
import { ALL_DAYS_MASK, daysOfWeekFromMask, InvalidHabitScheduleError, resolveHabitSchedule } from "./habit-schedule";

describe("resolveHabitSchedule", () => {
  it("defaults to daily with every day", () => {
    expect(resolveHabitSchedule(null, null)).toEqual({ frequency: "DAILY", daysOfWeekMask: ALL_DAYS_MASK });
    expect(resolveHabitSchedule("DAILY", [1, 3])).toEqual({ frequency: "DAILY", daysOfWeekMask: ALL_DAYS_MASK });
  });

  it("keeps the selected days", () => {
    expect(resolveHabitSchedule("SELECTED_DAYS", [1, 7])).toEqual({ frequency: "SELECTED_DAYS", daysOfWeekMask: 0b1000001 });
  });

  it.each([
    ["DAILY", [8]],
    ["DAILY", [0]],
    ["SELECTED_DAYS", [1, null]],
    ["SELECTED_DAYS", [2, 2]],
    ["SELECTED_DAYS", []],
    ["SELECTED_DAYS", null],
  ] as const)("rejects %s with %j", (frequency, days) => {
    expect(() => resolveHabitSchedule(frequency, days)).toThrow(InvalidHabitScheduleError);
  });
});

describe("daysOfWeekFromMask", () => {
  it("lists the days in order", () => {
    expect(daysOfWeekFromMask(ALL_DAYS_MASK)).toEqual([1, 2, 3, 4, 5, 6, 7]);
    expect(daysOfWeekFromMask(0b1000010)).toEqual([2, 7]);
  });
});
