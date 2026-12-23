/**
 * Parser for durations written as Spring Boot accepts them in configuration
 * (`DurationStyle.detectAndParse`, used for `SUBSCRIPTION_PERIOD`):
 *
 * - simple style: an integer with an optional sign and unit `ms`, `s`, `m`,
 *   `h` or `d` (case-insensitive); without a unit the value is in milliseconds
 *   (`30d`, `5m`, `500`);
 * - ISO-8601 style, as `java.time.Duration.parse` (`P30D`, `PT5M`, `PT0.5S`,
 *   `P1DT2H`); `Y`, `M` (months) and `W` are rejected, as in Java.
 *
 * Returns the duration in milliseconds, or `null` when Spring would reject the
 * text. No whitespace is trimmed, as in Spring. Differences from Java: values
 * that are not a whole number of milliseconds (`5ns`, `5us`, `PT0.0001S`) and
 * values beyond `Number.MAX_SAFE_INTEGER` milliseconds are rejected, because
 * JavaScript dates have millisecond precision.
 */
export function parseDuration(text: string): number | null {
  if (typeof text !== "string") return null;
  const millis = /^[+-]?[pP]/.test(text) ? parseIsoDuration(text) : parseSimpleDuration(text);
  if (millis === null) return null;
  if (millis > BigInt(Number.MAX_SAFE_INTEGER) || millis < -BigInt(Number.MAX_SAFE_INTEGER)) return null;
  return Number(millis);
}

const SIMPLE_PATTERN = /^([+-]?\d+)([a-zA-Z]{0,2})$/;
const SIMPLE_UNITS: ReadonlyMap<string, bigint> = new Map([
  ["", BigInt(1)],
  ["ms", BigInt(1)],
  ["s", BigInt(1_000)],
  ["m", BigInt(60_000)],
  ["h", BigInt(3_600_000)],
  ["d", BigInt(86_400_000)],
]);

function parseSimpleDuration(text: string): bigint | null {
  const match = SIMPLE_PATTERN.exec(text);
  if (!match) return null;
  const unit = SIMPLE_UNITS.get(match[2].toLowerCase());
  if (unit === undefined) return null;
  return BigInt(match[1]) * unit;
}

const ISO_PATTERN =
  /^([-+]?)P(?:([-+]?\d+)D)?(T(?:([-+]?\d+)H)?(?:([-+]?\d+)M)?(?:([-+]?\d+)(?:[.,](\d{0,9}))?S)?)?$/i;

function parseIsoDuration(text: string): bigint | null {
  const match = ISO_PATTERN.exec(text);
  if (!match) return null;
  const [, sign, days, timeSection, hours, minutes, seconds, fraction] = match;
  // "T" must be followed by at least one part, and the duration must have one.
  if (timeSection !== undefined && hours === undefined && minutes === undefined && seconds === undefined) return null;
  if (days === undefined && timeSection === undefined) return null;

  let fractionMillis = BigInt(0);
  if (fraction) {
    const nanos = fraction.padEnd(9, "0");
    if (!nanos.endsWith("000000")) return null;
    fractionMillis = BigInt(nanos.slice(0, 3));
    if (seconds!.startsWith("-")) fractionMillis = -fractionMillis;
  }
  const total =
    toBigInt(days) * BigInt(86_400_000) +
    toBigInt(hours) * BigInt(3_600_000) +
    toBigInt(minutes) * BigInt(60_000) +
    toBigInt(seconds) * BigInt(1_000) +
    fractionMillis;
  return sign === "-" ? -total : total;
}

function toBigInt(value: string | undefined): bigint {
  return value === undefined ? BigInt(0) : BigInt(value);
}
