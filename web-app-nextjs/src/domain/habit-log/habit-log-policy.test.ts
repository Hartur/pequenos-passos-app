import { describe, expect, it } from "vitest";
import { HABIT_FREQUENCIES } from "../habit/habit-frequency";
import { parseLocalDate, type LocalDate } from "../time/local-date";
import { parseZoneId, UTC, type ZoneId } from "../time/zone-id";
import {
  allowsNewLogOnArchivedHabit,
  InvalidHabitLogDateError,
  requireAllowedActivityDate,
  resolveDeclaredAt,
} from "./habit-log-policy";
import { HABIT_LOG_SOURCES } from "./habit-log-source";
import { HABIT_LOG_STATUSES } from "./habit-log-status";

const date = (text: string) => parseLocalDate(text) as LocalDate;
const zone = (id: string) => parseZoneId(id) as ZoneId;
const instant = (text: string) => new Date(text);

function allowed(activityDate: string, now: string, zoneId: ZoneId): boolean {
  try {
    requireAllowedActivityDate(date(activityDate), instant(now), zoneId);
    return true;
  } catch (error) {
    if (error instanceof InvalidHabitLogDateError) return false;
    throw error;
  }
}

describe("requireAllowedActivityDate", () => {
  it("allows today and one day tolerance", () => {
    const now = "2026-12-04T12:00:00Z";
    expect(allowed("2026-12-04", now, UTC)).toBe(true);
    expect(allowed("2026-12-05", now, UTC)).toBe(true);
  });

  it("rejects dates more than one day in the future", () => {
    expect(allowed("2026-12-06", "2026-12-04T12:00:00Z", UTC)).toBe(false);
  });

  it("uses the request time zone so travellers ahead of the account can log their local day", () => {
    // 10:30 UTC on Dec 4 is already Dec 5 in Kiritimati (UTC+14).
    const now = "2026-12-04T10:30:00Z";
    const kiritimati = zone("Pacific/Kiritimati");
    expect(allowed("2026-12-06", now, kiritimati)).toBe(true);
    expect(allowed("2026-12-07", now, kiritimati)).toBe(false);
  });

  it("never lets today be later than the latest date on Earth", () => {
    // At 08:00 UTC, +18:00 is already Dec 5, while UTC+14 is still Dec 4.
    const now = "2026-12-04T08:00:00Z";
    const impossibleOffset = zone("+18:00");
    expect(allowed("2026-12-05", now, impossibleOffset)).toBe(true);
    expect(allowed("2026-12-06", now, impossibleOffset)).toBe(false);
  });

  it("keeps the request date when it is behind UTC+14", () => {
    const now = "2026-12-04T23:30:00Z";
    const honolulu = zone("Pacific/Honolulu");
    // Honolulu is on Dec 4 (13:30), so Dec 6 is two days ahead and stays rejected.
    expect(allowed("2026-12-06", now, honolulu)).toBe(false);
    expect(allowed("2026-12-05", now, honolulu)).toBe(true);
  });

  it("carries the message used as the Problem Details detail", () => {
    expect(() => requireAllowedActivityDate(date("2026-12-10"), instant("2026-12-04T12:00:00Z"), UTC)).toThrow(
      "O registro não pode ter uma data futura além de um dia de tolerância.",
    );
  });

  it("always allows past dates", () => {
    expect(allowed("2000-01-01", "2026-12-04T12:00:00Z", zone("Etc/GMT+12"))).toBe(true);
  });

  it("switches day exactly at UTC+14 midnight", () => {
    const kiritimati = zone("Pacific/Kiritimati");
    // 09:59:59 UTC is 23:59:59 on Dec 4 in Kiritimati; 10:00 UTC is Dec 5.
    expect(allowed("2026-12-06", "2026-12-04T09:59:59Z", kiritimati)).toBe(false);
    expect(allowed("2026-12-06", "2026-12-04T10:00:00Z", kiritimati)).toBe(true);
    // Fixed +14:00 and UTC+14 prefixes behave the same way.
    expect(allowed("2026-12-06", "2026-12-04T10:00:00Z", zone("+14:00"))).toBe(true);
    expect(allowed("2026-12-06", "2026-12-04T10:00:00Z", zone("UTC+14"))).toBe(true);
  });

  it("offsets between +14 and +18 are capped at UTC+14", () => {
    const now = "2026-12-04T09:30:00Z"; // +15:00 is Dec 5 00:30, UTC+14 is Dec 4 23:30.
    expect(allowed("2026-12-06", now, zone("+15:00"))).toBe(false);
    expect(allowed("2026-12-05", now, zone("+15:00"))).toBe(true);
  });

  it("handles the last places on Earth to change date (UTC-12 and -18:00)", () => {
    const etcGmtPlus12 = zone("Etc/GMT+12"); // UTC-12
    const minusTwelve = zone("-12:00");
    // 11:59:59 UTC is still Dec 3 at UTC-12; 12:00 UTC is Dec 4.
    expect(allowed("2026-12-05", "2026-12-04T11:59:59Z", etcGmtPlus12)).toBe(false);
    expect(allowed("2026-12-04", "2026-12-04T11:59:59Z", etcGmtPlus12)).toBe(true);
    expect(allowed("2026-12-05", "2026-12-04T12:00:00Z", minusTwelve)).toBe(true);
    expect(allowed("2026-12-03", "2026-12-04T11:59:59Z", zone("-18:00"))).toBe(true);
    expect(allowed("2026-12-04", "2026-12-04T11:59:59Z", zone("-18:00"))).toBe(true);
    expect(allowed("2026-12-05", "2026-12-04T11:59:59Z", zone("-18:00"))).toBe(false);
  });

  it("follows daylight saving transitions of the request zone", () => {
    const newYork = zone("America/New_York");
    // Fall back on 2026-11-01: 03:59:59 UTC is still Oct 31 (EDT, UTC-4), 04:00 UTC is Nov 1.
    expect(allowed("2026-11-02", "2026-11-01T03:59:59Z", newYork)).toBe(false);
    expect(allowed("2026-11-02", "2026-11-01T04:00:00Z", newYork)).toBe(true);
    // Spring forward on 2026-03-08: 04:59:59 UTC is Mar 7 23:59:59 EST, 05:00 UTC is Mar 8.
    expect(allowed("2026-03-09", "2026-03-08T04:59:59Z", newYork)).toBe(false);
    expect(allowed("2026-03-09", "2026-03-08T05:00:00Z", newYork)).toBe(true);
    // Lord Howe (UTC+10:30, DST of 30 minutes from Oct 4 02:00 local): 13:30 UTC on Oct 3 is Oct 4 00:00.
    expect(allowed("2026-10-05", "2026-10-03T13:29:59Z", zone("Australia/Lord_Howe"))).toBe(false);
    expect(allowed("2026-10-05", "2026-10-03T13:30:00Z", zone("Australia/Lord_Howe"))).toBe(true);
  });

  it("handles a day skipped by the zone (Samoa, 2011-12-30)", () => {
    const apia = zone("Pacific/Apia");
    expect(allowed("2011-12-30", "2011-12-30T09:59:59Z", apia)).toBe(true);
    expect(allowed("2011-12-31", "2011-12-30T09:59:59Z", apia)).toBe(false);
    // After the jump Apia is at Dec 31 and Jan 1 is within the tolerance.
    expect(allowed("2012-01-01", "2011-12-30T10:00:00Z", apia)).toBe(true);
  });
});

describe("resolveDeclaredAt", () => {
  it("keeps the client moment unless it is in the future", () => {
    const now = instant("2026-12-04T12:00:00Z");
    const past = instant("2026-12-03T08:00:00Z");
    expect(resolveDeclaredAt(past, now)).toBe(past);
    expect(resolveDeclaredAt(new Date(now.getTime() + 60_000), now)).toBe(now);
    expect(resolveDeclaredAt(null, now)).toBe(now);
    expect(resolveDeclaredAt(undefined, now)).toBe(now);
  });
});

describe("allowsNewLogOnArchivedHabit", () => {
  it("allows only logs declared up to the archiving moment", () => {
    const archivedAt = instant("2026-12-04T12:00:00Z");
    expect(allowsNewLogOnArchivedHabit(new Date(archivedAt.getTime() - 1000), archivedAt)).toBe(true);
    expect(allowsNewLogOnArchivedHabit(archivedAt, archivedAt)).toBe(true);
    expect(allowsNewLogOnArchivedHabit(new Date(archivedAt.getTime() + 1000), archivedAt)).toBe(false);
  });
});

describe("enum wire values", () => {
  it("match the Java enums", () => {
    expect(HABIT_LOG_STATUSES).toEqual(["DONE", "PARTIALLY_DONE", "NOT_DONE"]);
    expect(HABIT_LOG_SOURCES).toEqual(["WEB", "ANDROID", "NOTIFICATION"]);
    expect(HABIT_FREQUENCIES).toEqual(["DAILY", "SELECTED_DAYS"]);
  });
});
