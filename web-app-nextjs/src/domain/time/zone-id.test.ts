import { describe, expect, it } from "vitest";
import { JAVA_REGION_ZONE_IDS } from "./java-zone-ids";
import { localDateAt, parseZoneId, UTC, zoneOffsetOfTotalSeconds } from "./zone-id";

// Expected values produced by `ZoneId.of(input).getId()` on the backend JDK
// (Temurin 25); null means Java throws DateTimeException.
const JAVA_ZONE_ID_ORACLE: ReadonlyArray<readonly [string, string | null]> = [
  ["", null],
  ["Z", "Z"],
  ["z", null],
  ["A", null],
  ["+", null],
  ["-", null],
  ["+5", "+05:00"],
  ["-5", "-05:00"],
  ["+05", "+05:00"],
  ["+5:30", null],
  ["+0530", "+05:30"],
  ["+05:30", "+05:30"],
  ["+05:3", null],
  ["+05:30:15", "+05:30:15"],
  ["+053015", "+05:30:15"],
  ["+05:30:1", null],
  ["+18:00", "+18:00"],
  ["+18", "+18:00"],
  ["+18:01", null],
  ["-18:00", "-18:00"],
  ["-18:00:01", null],
  ["+19", null],
  ["+05:60", null],
  ["+05:30:60", null],
  ["+-5", null],
  ["+ 5", null],
  ["+05:-1", null],
  ["+0a", null],
  ["UTC", "UTC"],
  ["UTC+3", "UTC+03:00"],
  ["UTC+03:00", "UTC+03:00"],
  ["UTC+0", "UTC"],
  ["UTC-00:00", "UTC"],
  ["GMT", "GMT"],
  ["GMT+03:00", "GMT+03:00"],
  ["GMT+3", "GMT+03:00"],
  ["GMT0", "GMT0"],
  ["GMT-0", "GMT"],
  ["UT", "UT"],
  ["UT-5", "UT-05:00"],
  ["UT+05:30", "UT+05:30"],
  ["UTC0", null],
  ["UTCX", null],
  ["UTC+", null],
  ["UTC+19", null],
  ["GMTfoo", null],
  ["UCT", "UCT"],
  ["Zulu", "Zulu"],
  ["Universal", "Universal"],
  ["Greenwich", "Greenwich"],
  ["SystemV/AST4", "SystemV/AST4"],
  ["PST", null],
  ["EST", null],
  ["MST", null],
  ["HST", null],
  ["EST5EDT", "EST5EDT"],
  ["CET", "CET"],
  ["ROC", null],
  ["Asia/Kolkata", "Asia/Kolkata"],
  ["Asia/Calcutta", "Asia/Calcutta"],
  ["US/Eastern", "US/Eastern"],
  ["america/sao_paulo", null],
  ["America/Sao_Paulo", "America/Sao_Paulo"],
  ["AMERICA/SAO_PAULO", null],
  ["Etc/GMT+5", "Etc/GMT+5"],
  ["Etc/GMT-14", "Etc/GMT-14"],
  ["Etc/Unknown", null],
  ["Factory", null],
  ["Pacific/Kanton", "Pacific/Kanton"],
  ["Pacific/Enderbury", "Pacific/Enderbury"],
  ["Europe/Kyiv", "Europe/Kyiv"],
  ["Europe/Kiev", "Europe/Kiev"],
  ["America/Ciudad_Juarez", "America/Ciudad_Juarez"],
  ["Antarctica/Troll", "Antarctica/Troll"],
  ["Pacific/Kiritimati", "Pacific/Kiritimati"],
  ["Pacific/Honolulu", "Pacific/Honolulu"],
  ["Etc/GMT-15", null],
  ["America/Sao_Paulo ", null],
  ["1America", null],
  ["Am", null],
  ["a", null],
  ["Europe/Lisbon", "Europe/Lisbon"],
  ["Australia/Lord_Howe", "Australia/Lord_Howe"],
  ["America/Nuuk", "America/Nuuk"],
  ["America/Godthab", "America/Godthab"],
];

// Expected values produced by `LocalDate.ofInstant(Instant.parse(a), ZoneId.of(b))`.
const JAVA_LOCAL_DATE_ORACLE: ReadonlyArray<readonly [string, string, string]> = [
  ["2026-03-08T06:59:59Z", "America/New_York", "2026-03-08"],
  ["2026-03-08T07:00:00Z", "America/New_York", "2026-03-08"],
  ["2026-11-01T03:59:59Z", "America/New_York", "2026-10-31"],
  ["2026-11-01T04:00:00Z", "America/New_York", "2026-11-01"],
  ["2026-11-01T05:30:00Z", "America/New_York", "2026-11-01"],
  ["2026-10-24T23:30:00Z", "Europe/Lisbon", "2026-10-25"],
  ["2026-10-25T00:30:00Z", "Europe/Lisbon", "2026-10-25"],
  ["2026-10-04T13:29:59Z", "Australia/Lord_Howe", "2026-10-05"],
  ["2026-10-04T13:30:00Z", "Australia/Lord_Howe", "2026-10-05"],
  ["2011-12-30T09:59:59Z", "Pacific/Apia", "2011-12-29"],
  ["2011-12-30T10:00:00Z", "Pacific/Apia", "2011-12-31"],
  ["2026-12-04T09:59:59Z", "Pacific/Kiritimati", "2026-12-04"],
  ["2026-12-04T10:00:00Z", "Pacific/Kiritimati", "2026-12-05"],
  ["2026-12-04T11:59:59Z", "Etc/GMT+12", "2026-12-03"],
  ["2026-12-04T12:00:00Z", "Etc/GMT+12", "2026-12-04"],
  ["2026-12-04T02:59:59Z", "America/Sao_Paulo", "2026-12-03"],
  ["2026-12-04T03:00:00Z", "America/Sao_Paulo", "2026-12-04"],
  ["2026-12-04T23:30:00Z", "Pacific/Honolulu", "2026-12-04"],
  ["1969-12-31T23:59:59.999Z", "UTC", "1969-12-31"],
  ["1900-01-01T00:00:00Z", "Asia/Kolkata", "1900-01-01"],
  ["2026-02-28T23:00:00Z", "+01:00", "2026-03-01"],
  ["2028-02-28T23:00:00Z", "+01:00", "2028-02-29"],
  ["2026-12-04T05:59:30Z", "+18:00", "2026-12-04"],
  ["2026-12-04T06:00:00Z", "+18:00", "2026-12-05"],
  ["2026-12-04T17:59:59Z", "-18:00", "2026-12-03"],
  ["2026-12-04T18:00:00Z", "-18:00", "2026-12-04"],
  ["2026-12-04T18:29:45Z", "+05:30:15", "2026-12-05"],
  ["2026-12-04T18:29:44Z", "+05:30:15", "2026-12-04"],
];

describe("parseZoneId", () => {
  it.each(JAVA_ZONE_ID_ORACLE)("parses %j as ZoneId.of does", (input, expectedId) => {
    expect(parseZoneId(input)?.id ?? null).toBe(expectedId);
  });

  it("computes fixed offsets with arithmetic", () => {
    expect(parseZoneId("+05:30:15")).toEqual({ kind: "offset", id: "+05:30:15", totalSeconds: 19815 });
    expect(parseZoneId("-18:00")).toEqual({ kind: "offset", id: "-18:00", totalSeconds: -64800 });
    expect(parseZoneId("GMT-03:30")).toEqual({ kind: "offset", id: "GMT-03:30", totalSeconds: -12600 });
    expect(parseZoneId("-00:00")).toEqual({ kind: "offset", id: "Z", totalSeconds: 0 });
    expect(parseZoneId("America/Sao_Paulo")).toEqual({ kind: "region", id: "America/Sao_Paulo" });
  });

  it("rejects ids that Intl accepts but Java does not", () => {
    for (const id of ["america/sao_paulo", "PST", "ROC", "EST", "utc", "Etc/Unknown", "Factory"]) {
      expect(parseZoneId(id)).toBeNull();
    }
  });

  it("rejects non-string and control characters", () => {
    expect(parseZoneId(undefined as unknown as string)).toBeNull();
    expect(parseZoneId("America/Sao_Paulo\n")).toBeNull();
    expect(parseZoneId("../../etc/passwd")).toBeNull();
    expect(parseZoneId("__proto__")).toBeNull();
  });

  it("knows every id of the JDK snapshot through Intl", () => {
    for (const id of JAVA_REGION_ZONE_IDS) {
      expect(parseZoneId(id), id).not.toBeNull();
    }
  });
});

describe("zoneOffsetOfTotalSeconds", () => {
  it("accepts the Java range and rejects beyond ±18:00", () => {
    expect(zoneOffsetOfTotalSeconds(14 * 3600).id).toBe("+14:00");
    expect(zoneOffsetOfTotalSeconds(0)).toEqual(UTC);
    expect(() => zoneOffsetOfTotalSeconds(18 * 3600 + 1)).toThrow(RangeError);
    expect(() => zoneOffsetOfTotalSeconds(0.5)).toThrow(RangeError);
  });
});

describe("localDateAt", () => {
  it.each(JAVA_LOCAL_DATE_ORACLE)("at %s in %s is %s", (instant, zone, expected) => {
    expect(localDateAt(new Date(instant), parseZoneId(zone)!)).toBe(expected);
  });

  it("rejects an invalid instant", () => {
    expect(() => localDateAt(new Date(Number.NaN), UTC)).toThrow(RangeError);
    expect(() => localDateAt(new Date(Number.NaN), parseZoneId("Europe/Lisbon")!)).toThrow(RangeError);
  });
});
