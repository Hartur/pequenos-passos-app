/**
 * Calendar date without time or time zone, the counterpart of
 * `java.time.LocalDate`. Kept as its ISO text (`YYYY-MM-DD`), which is also the
 * format of the API and of PostgreSQL `date` columns, so values can be compared
 * as strings. Only {@link parseLocalDate} and the functions in this module
 * create values of this type.
 */
export type LocalDate = string & { readonly __brand: "LocalDate" };

const LOCAL_DATE_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/;
const MILLIS_PER_DAY = 86_400_000;

/**
 * Strict `YYYY-MM-DD` parser that rejects impossible dates such as
 * `2026-02-30`. Unlike `LocalDate.parse`, signed years with more than four
 * digits (`+10000-01-01`) are not accepted.
 */
export function parseLocalDate(text: string): LocalDate | null {
  const match = LOCAL_DATE_PATTERN.exec(text);
  if (!match) return null;
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  if (month < 1 || month > 12 || day < 1 || day > lengthOfMonth(year, month)) return null;
  return text as LocalDate;
}

export function isLeapYear(year: number): boolean {
  return (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0;
}

/** Number of days in the month (1-12) of the given year. */
export function lengthOfMonth(year: number, month: number): number {
  if (month === 2) return isLeapYear(year) ? 29 : 28;
  return month === 4 || month === 6 || month === 9 || month === 11 ? 30 : 31;
}

/** Days since 1970-01-01, like `LocalDate.toEpochDay()`. */
export function toEpochDay(date: LocalDate): number {
  const [year, month, day] = date.split("-").map(Number);
  const utc = new Date(0);
  utc.setUTCFullYear(year, month - 1, day);
  return Math.floor(utc.getTime() / MILLIS_PER_DAY);
}

/** Date for a count of days since 1970-01-01, like `LocalDate.ofEpochDay()`. */
export function fromEpochDay(epochDay: number): LocalDate {
  if (!Number.isSafeInteger(epochDay)) throw new RangeError("Dia inválido.");
  const utc = new Date(epochDay * MILLIS_PER_DAY);
  const year = utc.getUTCFullYear();
  if (Number.isNaN(year) || year < 0 || year > 9999) throw new RangeError("Data fora do intervalo suportado.");
  return formatLocalDate(year, utc.getUTCMonth() + 1, utc.getUTCDate());
}

export function plusDays(date: LocalDate, days: number): LocalDate {
  return fromEpochDay(toEpochDay(date) + days);
}

/** Negative, zero or positive, like `LocalDate.compareTo`. */
export function compareLocalDates(a: LocalDate, b: LocalDate): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

export function isAfter(a: LocalDate, b: LocalDate): boolean {
  return a > b;
}

/** Date of an instant at a fixed offset from UTC, in seconds. */
export function localDateAtOffset(instant: Date, offsetSeconds: number): LocalDate {
  const millis = instant.getTime();
  if (!Number.isFinite(millis)) throw new RangeError("Instante inválido.");
  return fromEpochDay(Math.floor((millis + offsetSeconds * 1000) / MILLIS_PER_DAY));
}

export function formatLocalDate(year: number, month: number, day: number): LocalDate {
  const text = `${String(year).padStart(4, "0")}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
  const date = parseLocalDate(text);
  if (date === null) throw new RangeError("Data inválida.");
  return date;
}
