import { describe, expect, it } from "vitest";
import type { Habit } from "@/client/api/habit-models";
import { dateKey, dayState, isScheduled, statusForQuantity, weekOf } from "./record-state";

describe("record state", () => {
  const habit: Habit = { id: "h", name: "Leitura", frequency: "SELECTED_DAYS", daysOfWeek: [1, 7], startDate: "2026-12-14" };

  it("builds the week from Monday to Sunday, across months", () => {
    expect(weekOf("2027-01-03")).toEqual(["2026-12-28", "2026-12-29", "2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02", "2027-01-03"]);
    expect(weekOf("2026-12-14")[0]).toBe("2026-12-14");
  });

  it("formats the local date with zero padding", () => {
    expect(dateKey(new Date(2026, 0, 5))).toBe("2026-01-05");
  });

  it("schedules by weekday, start date and archive", () => {
    expect(isScheduled(habit, "2026-12-14")).toBe(true); // segunda
    expect(isScheduled(habit, "2026-12-20")).toBe(true); // domingo
    expect(isScheduled(habit, "2026-12-15")).toBe(false);
    expect(isScheduled(habit, "2026-12-07")).toBe(false); // antes do início
    expect(isScheduled({ ...habit, archivedAt: "2026-12-15T00:00:00Z" }, "2026-12-14")).toBe(false);
  });

  it("derives the status from the quantity, including decimal goals", () => {
    expect(statusForQuantity(0, 10)).toBe("NOT_DONE");
    expect(statusForQuantity(0.5, 1)).toBe("PARTIALLY_DONE");
    expect(statusForQuantity(10, 10)).toBe("DONE");
  });

  it("summarizes a day without treating missing records as failure", () => {
    expect(dayState([])).toBe("none");
    expect(dayState(["none", "none"])).toBe("none");
    expect(dayState(["done", "done"])).toBe("done");
    expect(dayState(["done", "none"])).toBe("partial");
    expect(dayState(["not-done", "none"])).toBe("not-done");
  });
});
