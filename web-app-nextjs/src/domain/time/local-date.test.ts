import { describe, expect, it } from "vitest";
import {
  compareLocalDates,
  fromEpochDay,
  isAfter,
  lengthOfMonth,
  parseLocalDate,
  plusDays,
  toEpochDay,
  type LocalDate,
} from "./local-date";

const date = (text: string) => parseLocalDate(text) as LocalDate;

describe("parseLocalDate", () => {
  it.each(["2026-12-04", "2028-02-29", "2000-02-29", "0000-01-01", "9999-12-31"])("accepts %s", (text) => {
    expect(parseLocalDate(text)).toBe(text);
  });

  it.each([
    "2026-02-29",
    "1900-02-29",
    "2026-02-30",
    "2026-04-31",
    "2026-13-01",
    "2026-00-10",
    "2026-01-00",
    "2026-1-01",
    "26-01-01",
    "+10000-01-01",
    "2026-01-01T00:00",
    " 2026-01-01",
    "2026/01/01",
    "",
  ])("rejects %j", (text) => {
    expect(parseLocalDate(text)).toBeNull();
  });
});

describe("date arithmetic", () => {
  it("converts to and from epoch days", () => {
    expect(toEpochDay(date("1970-01-01"))).toBe(0);
    expect(toEpochDay(date("1969-12-31"))).toBe(-1);
    expect(toEpochDay(date("2026-12-04"))).toBe(20791);
    expect(fromEpochDay(20791)).toBe("2026-12-04");
    // Two-digit years must not be read as 19xx, as Date.UTC would do.
    expect(fromEpochDay(toEpochDay(date("0050-03-01")))).toBe("0050-03-01");
    expect(toEpochDay(date("0050-03-01"))).toBe(-701_206);
  });

  it("adds days across months, years and leap days", () => {
    expect(plusDays(date("2026-12-31"), 1)).toBe("2027-01-01");
    expect(plusDays(date("2028-02-28"), 1)).toBe("2028-02-29");
    expect(plusDays(date("2026-02-28"), 1)).toBe("2026-03-01");
    expect(plusDays(date("2026-03-01"), -1)).toBe("2026-02-28");
  });

  it("compares dates", () => {
    expect(compareLocalDates(date("2026-12-04"), date("2026-12-05"))).toBeLessThan(0);
    expect(compareLocalDates(date("2026-12-05"), date("2026-12-05"))).toBe(0);
    expect(isAfter(date("2027-01-01"), date("2026-12-31"))).toBe(true);
    expect(isAfter(date("2026-12-31"), date("2026-12-31"))).toBe(false);
  });

  it("knows month lengths", () => {
    expect(lengthOfMonth(2024, 2)).toBe(29);
    expect(lengthOfMonth(2100, 2)).toBe(28);
    expect(lengthOfMonth(2026, 4)).toBe(30);
    expect(lengthOfMonth(2026, 12)).toBe(31);
  });

  it("rejects days outside the supported range", () => {
    expect(() => fromEpochDay(Number.NaN)).toThrow(RangeError);
    expect(() => fromEpochDay(10_000_000)).toThrow(RangeError);
  });
});

