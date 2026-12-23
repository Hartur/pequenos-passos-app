import { describe, expect, it } from "vitest";
import {
  AccountProfileViolation,
  applyProfileUpdate,
  parseTimezone,
  timezoneForRegistration,
  type Profile,
} from "./account-profile-policy";

// Port of AccountProfilePolicyTests (backend-api).
const current: Profile = { displayName: "Ana", timezone: "America/Sao_Paulo" };

describe("account profile policy", () => {
  it("keeps the current profile for null fields", () => {
    expect(applyProfileUpdate(current, null, null)).toEqual(current);
    expect(applyProfileUpdate(current, undefined, undefined)).toEqual(current);
  });

  it("trims the display name", () => {
    expect(applyProfileUpdate(current, "  Bia  ", null)).toEqual({ displayName: "Bia", timezone: "America/Sao_Paulo" });
  });

  it("rejects a blank display name", () => {
    expectViolation(() => applyProfileUpdate(current, "   ", null), "INVALID_DISPLAY_NAME");
  });

  it("checks the display name before the timezone", () => {
    expectViolation(() => applyProfileUpdate(current, "", "Not/AZone"), "INVALID_DISPLAY_NAME");
  });

  it("replaces the timezone with a valid one", () => {
    expect(applyProfileUpdate(current, null, "Europe/Lisbon")).toEqual({ displayName: "Ana", timezone: "Europe/Lisbon" });
  });

  it("rejects an invalid or blank timezone on update", () => {
    expectViolation(() => applyProfileUpdate(current, null, "Not/AZone"), "INVALID_TIMEZONE");
    expectViolation(() => applyProfileUpdate(current, null, ""), "INVALID_TIMEZONE");
    expectViolation(() => applyProfileUpdate(current, null, "  "), "INVALID_TIMEZONE");
  });

  it("defaults a missing or blank registration timezone to UTC", () => {
    expect(timezoneForRegistration(null)).toBe("UTC");
    expect(timezoneForRegistration(undefined)).toBe("UTC");
    expect(timezoneForRegistration("  ")).toBe("UTC");
    expect(timezoneForRegistration("America/Sao_Paulo")).toBe("America/Sao_Paulo");
  });

  it("rejects an invalid registration timezone", () => {
    expectViolation(() => timezoneForRegistration("Not/AZone"), "INVALID_TIMEZONE");
  });

  it("follows Java ZoneId: case-sensitive, region ids as given, offsets normalized", () => {
    expectViolation(() => parseTimezone("utc"), "INVALID_TIMEZONE");
    expectViolation(() => parseTimezone(" UTC"), "INVALID_TIMEZONE");
    expectViolation(() => parseTimezone("america/sao_paulo"), "INVALID_TIMEZONE");
    expectViolation(() => parseTimezone("us/eastern"), "INVALID_TIMEZONE");
    expect(parseTimezone("UTC")).toBe("UTC");
    expect(parseTimezone("Etc/UTC")).toBe("Etc/UTC");
    expect(parseTimezone("US/Eastern")).toBe("US/Eastern");
    expect(parseTimezone("+03:00")).toBe("+03:00");
    expect(parseTimezone("+3")).toBe("+03:00");
  });

  it("does not trim a display name with Unicode spaces that Java keeps", () => {
    expect(applyProfileUpdate(current, "\u00A0Bia", null).displayName).toBe("\u00A0Bia");
  });
});

function expectViolation(action: () => unknown, code: string) {
  try {
    action();
  } catch (error) {
    expect(error).toBeInstanceOf(AccountProfileViolation);
    expect((error as AccountProfileViolation).code).toBe(code);
    return;
  }
  throw new Error(`expected ${code}`);
}
