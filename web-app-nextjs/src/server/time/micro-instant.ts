import { parseLocalDate } from "@/domain/time/local-date";
import { dbTimestampToEpochMicros, toInstantJson } from "@/server/http/instant";

/**
 * Instants with microsecond precision, the precision PostgreSQL keeps and the
 * Spring API truncates to. A JavaScript `Date` keeps only milliseconds, which
 * would reorder declarations made in the same millisecond, so timestamps that
 * are compared or stored go through these helpers as microseconds since the
 * epoch (`bigint`) and travel to the database as ISO-8601 text.
 */
export type EpochMicros = bigint;

const MICROS_PER_MILLI = BigInt(1000);
const MICROS_PER_SECOND = BigInt(1_000_000);
/** 9999-12-31T23:59:59Z: later instants are rejected like an unparseable value. */
const MAX_EPOCH_SECONDS = 253_402_300_799;
const MIN_EPOCH_SECONDS = -62_167_219_200; // 0000-01-01T00:00:00Z

function floorDiv(value: bigint, divisor: bigint): bigint {
  const quotient = value / divisor;
  return value % divisor !== BigInt(0) && value < BigInt(0) ? quotient - BigInt(1) : quotient;
}

/** ISO-8601 text in UTC with six fraction digits, accepted by `timestamptz` parameters. */
export function epochMicrosToIso(micros: EpochMicros): string {
  const millis = floorDiv(micros, MICROS_PER_MILLI);
  const date = new Date(Number(millis));
  const fraction = String(micros - floorDiv(micros, MICROS_PER_SECOND) * MICROS_PER_SECOND).padStart(6, "0");
  return `${date.toISOString().slice(0, 19)}.${fraction}Z`;
}

/** The JSON form of a Java `Instant` (fraction in groups of three digits). */
export function epochMicrosToJson(micros: EpochMicros): string {
  return toInstantJson(epochMicrosToIso(micros));
}

export function epochMicrosToDate(micros: EpochMicros): Date {
  return new Date(Number(floorDiv(micros, MICROS_PER_MILLI)));
}

export function dbTimestampToMicros(value: string): EpochMicros {
  return dbTimestampToEpochMicros(value);
}

const ISO_INSTANT =
  /^(\d{4}-\d{2}-\d{2})[Tt](\d{2}):(\d{2})(?::(\d{2})(?:[.,](\d{1,9}))?)?(?:([Zz])|([+-])(\d{2})(?::?(\d{2})(?::?(\d{2}))?)?)$/;

/**
 * Parses an instant as Jackson binds a Java `Instant`: ISO-8601 text with `Z`
 * or an offset (`2026-12-22T10:15:30.123456Z`, `...+03:00`), or a JSON number
 * of seconds since the epoch with an optional fraction. Digits beyond the
 * microsecond are truncated, as the API does before storing. Returns `null`
 * when the value cannot be bound.
 */
export function parseJsonInstant(value: unknown): EpochMicros | null {
  if (typeof value === "number") {
    return Number.isFinite(value) ? fromEpochSeconds(value) : null;
  }
  if (typeof value !== "string") {
    return null;
  }
  const match = ISO_INSTANT.exec(value);
  if (!match) {
    return null;
  }
  const [, datePart, hourText, minuteText, secondText = "0", fraction = "", zulu, sign, offsetHours, offsetMinutes, offsetSeconds] =
    match;
  const date = parseLocalDate(datePart);
  const hour = Number(hourText);
  const minute = Number(minuteText);
  const second = Number(secondText);
  if (date === null || hour > 23 || minute > 59 || second > 59) {
    return null;
  }
  let offset = 0;
  if (zulu === undefined) {
    const hours = Number(offsetHours);
    const minutes = Number(offsetMinutes ?? 0);
    const seconds = Number(offsetSeconds ?? 0);
    if (hours > 18 || minutes > 59 || seconds > 59) {
      return null;
    }
    offset = (sign === "-" ? -1 : 1) * (hours * 3600 + minutes * 60 + seconds);
    if (Math.abs(offset) > 18 * 3600) {
      return null;
    }
  }
  const [year, month, day] = date.split("-").map(Number);
  const utc = new Date(0);
  utc.setUTCFullYear(year, month - 1, day);
  utc.setUTCHours(hour, minute, second, 0);
  const epochSeconds = utc.getTime() / 1000 - offset;
  if (epochSeconds > MAX_EPOCH_SECONDS || epochSeconds < MIN_EPOCH_SECONDS) {
    return null;
  }
  return BigInt(epochSeconds) * MICROS_PER_SECOND + BigInt(fraction.padEnd(6, "0").slice(0, 6));
}

function fromEpochSeconds(seconds: number): EpochMicros | null {
  if (seconds > MAX_EPOCH_SECONDS || seconds < MIN_EPOCH_SECONDS) {
    return null;
  }
  const whole = Math.trunc(seconds);
  const fractionMicros = Math.trunc(Math.round((seconds - whole) * 1e9) / 1000);
  return BigInt(whole) * MICROS_PER_SECOND + BigInt(fractionMicros);
}
