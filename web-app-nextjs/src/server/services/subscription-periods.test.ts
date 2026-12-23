import { describe, expect, it } from "vitest";
import { dbTimestampToMicros, epochMicrosToIso } from "@/server/time/micro-instant";
import { endOfPeriodMicros, removalDateMicros, renewalStartMicros } from "./subscription-periods";

const at = (text: string) => dbTimestampToMicros(text);
const DAY = 86_400_000;

describe("subscription periods in microseconds", () => {
  it("ends the period keeping the microseconds", () => {
    expect(epochMicrosToIso(endOfPeriodMicros(at("2026-12-01 10:00:00.123456+00"), 30 * DAY))).toBe(
      "2026-12-31T10:00:00.123456Z",
    );
  });

  it("renews from the previous end and catches up after missed periods", () => {
    const end = at("2026-12-01 10:00:00.123456+00");
    expect(renewalStartMicros(end, at("2026-12-01 10:40:00+00"), 30 * DAY)).toBe(end);
    expect(epochMicrosToIso(renewalStartMicros(end, at("2027-02-04 10:00:00+00"), 30 * DAY))).toBe(
      "2027-01-30T10:00:00.123456Z",
    );
    expect(renewalStartMicros(end, at("2026-11-01 00:00:00+00"), 30 * DAY)).toBe(end);
  });

  it("schedules the removal three months later with the same microseconds", () => {
    expect(epochMicrosToIso(removalDateMicros(at("2026-01-31 12:00:00.000789+00")))).toBe(
      "2026-04-30T12:00:00.000789Z",
    );
  });

  it("rejects a non-positive period", () => {
    expect(() => endOfPeriodMicros(at("2026-12-01 10:00:00+00"), 0)).toThrow(RangeError);
    expect(() => renewalStartMicros(at("2026-12-01 10:00:00+00"), at("2026-12-02 10:00:00+00"), -1)).toThrow(RangeError);
  });
});
