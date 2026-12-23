import { describe, expect, it } from "vitest";
import {
  DEFAULT_SUBSCRIPTION_PERIOD,
  endOfPeriod,
  parseSubscriptionPeriod,
  removalDate,
  renewalStart,
} from "./subscription-period-policy";
import { SUBSCRIPTION_STATUSES } from "./subscription-status";

const instant = (text: string) => new Date(text);
const MINUTE = 60_000;
const DAY = 86_400_000;

describe("SubscriptionPeriodPolicy", () => {
  it("calculates configurable period end", () => {
    expect(endOfPeriod(instant("2026-12-01T10:00:00Z"), 5 * MINUTE)).toEqual(instant("2026-12-01T10:05:00Z"));
  });

  it("renewal starts at previous period end regardless of scheduler delay", () => {
    const previousEnd = instant("2026-12-01T10:00:00Z");
    expect(renewalStart(previousEnd, instant("2026-12-01T10:59:00Z"), 30 * DAY)).toEqual(previousEnd);
  });

  it("renewal after several missed periods catches up to the period containing now", () => {
    const previousEnd = instant("2026-12-01T10:00:00Z");
    expect(renewalStart(previousEnd, instant("2027-02-05T00:00:00Z"), 30 * DAY)).toEqual(
      instant("2027-01-30T10:00:00Z"),
    );
  });

  it("renewal at exact period boundary starts the next period", () => {
    const previousEnd = instant("2026-12-01T10:00:00Z");
    expect(renewalStart(previousEnd, previousEnd, 30 * DAY)).toEqual(previousEnd);
    expect(renewalStart(previousEnd, instant("2026-12-31T10:00:00Z"), 30 * DAY)).toEqual(
      instant("2026-12-31T10:00:00Z"),
    );
  });

  it("renewal one millisecond before a boundary stays in the current period", () => {
    const previousEnd = instant("2026-12-01T10:00:00Z");
    expect(renewalStart(previousEnd, instant("2026-12-31T09:59:59.999Z"), 30 * DAY)).toEqual(previousEnd);
  });

  it("renewal when now is before the previous end starts at the previous end", () => {
    const previousEnd = instant("2026-12-01T10:00:00Z");
    expect(renewalStart(previousEnd, instant("2026-11-01T00:00:00Z"), 30 * DAY)).toEqual(previousEnd);
  });

  it("renewal with a tiny period after a long stop does not iterate per period", () => {
    const previousEnd = instant("2020-01-01T00:00:00Z");
    expect(renewalStart(previousEnd, instant("2026-12-01T10:00:00.5Z"), 1)).toEqual(
      instant("2026-12-01T10:00:00.5Z"),
    );
  });

  it("schedules removal three calendar months after downgrade", () => {
    expect(removalDate(instant("2026-01-31T12:00:00Z"))).toEqual(instant("2026-04-30T12:00:00Z"));
  });

  it("removal date clamps to February and crosses years", () => {
    expect(removalDate(instant("2026-11-30T08:15:00Z"))).toEqual(instant("2027-02-28T08:15:00Z"));
    expect(removalDate(instant("2027-11-30T08:15:00Z"))).toEqual(instant("2028-02-29T08:15:00Z"));
    expect(removalDate(instant("2026-10-15T23:59:59.999Z"))).toEqual(instant("2027-01-15T23:59:59.999Z"));
  });

  it("rejects non-positive periods", () => {
    expect(() => endOfPeriod(new Date(), 0)).toThrow(RangeError);
    expect(() => endOfPeriod(new Date(), -1)).toThrow(RangeError);
    expect(() => endOfPeriod(new Date(), Number.NaN)).toThrow(RangeError);
    expect(() => renewalStart(new Date(), new Date(), 0)).toThrow(RangeError);
  });

  it("rejects invalid instants", () => {
    expect(() => endOfPeriod(new Date(Number.NaN), DAY)).toThrow(RangeError);
    expect(() => removalDate(new Date(Number.NaN))).toThrow(RangeError);
  });
});

describe("parseSubscriptionPeriod", () => {
  it("reads the Spring formats", () => {
    expect(parseSubscriptionPeriod(DEFAULT_SUBSCRIPTION_PERIOD)).toBe(30 * DAY);
    expect(parseSubscriptionPeriod("5m")).toBe(5 * MINUTE);
    expect(parseSubscriptionPeriod("PT5M")).toBe(5 * MINUTE);
  });

  it.each(["0d", "-1d", "PT0S", "", "30 d", "P1M"])("rejects %j", (text) => {
    expect(() => parseSubscriptionPeriod(text)).toThrow(RangeError);
  });
});

describe("SubscriptionStatus", () => {
  it("matches the Java enum", () => {
    expect(SUBSCRIPTION_STATUSES).toEqual(["ACTIVE", "CANCELED", "EXPIRED"]);
  });
});
