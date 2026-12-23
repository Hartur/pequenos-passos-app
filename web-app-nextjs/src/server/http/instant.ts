/**
 * Timestamps as the Spring API writes them. Drizzle columns in `mode: "string"`
 * return PostgreSQL text (`2026-12-22 10:15:30.123456+00`), and Jackson writes
 * a Java `Instant` as ISO-8601 in UTC with the fraction in groups of three
 * digits (`2026-12-22T10:15:30.123456Z`, `...30.120Z`, `...30Z`).
 */

const PG_TIMESTAMPTZ = /^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,6}))?(?:([+-])(\d{2})(?::?(\d{2}))?(?::?(\d{2}))?|Z)$/;

interface ParsedTimestamp {
  /** Whole seconds since the epoch, in milliseconds. */
  epochMillis: number;
  /** Fraction of the second, as six digits. */
  micros: string;
}

function parse(value: string): ParsedTimestamp {
  const match = PG_TIMESTAMPTZ.exec(value);
  if (!match) {
    throw new Error("Unsupported timestamp format");
  }
  const [, year, month, day, hour, minute, second, fraction = "", sign, offsetHours, offsetMinutes, offsetSeconds] = match;
  const offset =
    sign === undefined
      ? 0
      : (sign === "-" ? -1 : 1) *
        (Number(offsetHours) * 3600 + Number(offsetMinutes ?? 0) * 60 + Number(offsetSeconds ?? 0));
  const local = Date.UTC(Number(year), Number(month) - 1, Number(day), Number(hour), Number(minute), Number(second));
  return { epochMillis: local - offset * 1000, micros: fraction.padEnd(6, "0") };
}

/** A database timestamp with time zone as a `Date` (millisecond precision). */
export function parseDbTimestamp(value: string): Date {
  const { epochMillis, micros } = parse(value);
  return new Date(epochMillis + Math.floor(Number(micros) / 1000));
}

/** A database timestamp with time zone in the JSON form of a Java `Instant`, keeping microseconds. */
export function toInstantJson(value: string): string {
  const { epochMillis, micros } = parse(value);
  const base = new Date(epochMillis).toISOString().slice(0, 19);
  return `${base}${javaFraction(micros)}Z`;
}

/** A database timestamp with time zone as microseconds since the epoch, without losing precision. */
export function dbTimestampToEpochMicros(value: string): bigint {
  const { epochMillis, micros } = parse(value);
  return BigInt(epochMillis) * BigInt(1000) + BigInt(micros);
}

/** A `Date` in the JSON form of a Java `Instant`. */
export function dateToInstantJson(date: Date): string {
  const base = date.toISOString().slice(0, 19);
  return `${base}${javaFraction(String(date.getUTCMilliseconds()).padStart(3, "0").padEnd(6, "0"))}Z`;
}

function javaFraction(micros: string): string {
  if (micros === "000000") {
    return "";
  }
  return `.${micros.endsWith("000") ? micros.slice(0, 3) : micros}`;
}
