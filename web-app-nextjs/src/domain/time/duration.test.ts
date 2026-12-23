import { describe, expect, it } from "vitest";
import { parseDuration } from "./duration";

// Expected values from Spring Boot 4.1 `ApplicationConversionService` converting
// the text to `java.time.Duration` (as `@Value("${subscription.period}")` does),
// in milliseconds; null means Spring rejects the text.
const SPRING_DURATION_ORACLE: ReadonlyArray<readonly [string, number | null]> = [
  ["30d", 30 * 86_400_000],
  ["5m", 300_000],
  ["10s", 10_000],
  ["500ms", 500],
  ["1h", 3_600_000],
  ["30", 30],
  ["30D", 30 * 86_400_000],
  ["30Ms", 30],
  ["-1d", -86_400_000],
  ["0d", 0],
  ["+5m", 300_000],
  ["PT5M", 300_000],
  ["pt5m", 300_000],
  ["P30D", 30 * 86_400_000],
  ["p30d", 30 * 86_400_000],
  ["P1W", null],
  ["P1M", null],
  ["P1Y", null],
  ["PT0.5S", 500],
  ["PT0,5S", 500],
  ["PT1.1234567891S", null],
  ["-PT5M", -300_000],
  ["P-1D", -86_400_000],
  ["PT-5M", -300_000],
  ["P1DT2H", 26 * 3_600_000],
  ["PT", null],
  ["P", null],
  ["P1DT", null],
  [" 30d ", null],
  ["30d ", null],
  ["1.5h", null],
  ["5x", null],
  ["1dd", null],
  ["99999999999999999999d", null],
  ["P2D3H", null],
  ["PT1H30M", 5_400_000],
  ["PT1M-30S", 30_000],
  ["+PT5M", 300_000],
];

describe("parseDuration", () => {
  it.each(SPRING_DURATION_ORACLE)("parses %j as Spring does", (text, expected) => {
    expect(parseDuration(text)).toBe(expected);
  });

  it("rejects the empty text, which Spring turns into a startup failure", () => {
    expect(parseDuration("")).toBeNull();
  });

  it("rejects values Java accepts but JavaScript dates cannot represent", () => {
    expect(parseDuration("5ns")).toBeNull();
    expect(parseDuration("5us")).toBeNull();
    expect(parseDuration("PT1.123456789S")).toBeNull();
    expect(parseDuration("9223372036854775807ms")).toBeNull();
  });

  it("keeps fractional seconds that are whole milliseconds and their sign", () => {
    expect(parseDuration("PT1.25S")).toBe(1_250);
    expect(parseDuration("PT-0.5S")).toBe(-500);
    expect(parseDuration("PT1.S")).toBe(1_000);
  });
});
