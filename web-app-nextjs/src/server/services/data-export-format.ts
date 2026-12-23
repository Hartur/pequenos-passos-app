import "server-only";
import { zipSync } from "fflate";
import { toInstantJson } from "@/server/http/instant";

/**
 * CSV and ZIP format of the LGPD data export, byte-compatible in content with
 * Spring's `DataExportZipFactory`: UTF-8 with BOM, `;` separator, CRLF line
 * ends, every field quoted with inner quotes doubled, and values written as
 * Java's `toString()` writes them.
 */

const UTF8_BOM = new Uint8Array([0xef, 0xbb, 0xbf]);
const FORMULA_PREFIXES = "=+-@\t\r";

/** A CSV row: each field already converted with `value`, `userText` and the other helpers. */
export type CsvRow = readonly string[];

/** Always quoted, with inner quotes doubled. */
export function quote(value: string | null | undefined): string {
  return `"${(value ?? "").replaceAll('"', '""')}"`;
}

/**
 * Text typed by the person: an apostrophe is prepended when it starts with a
 * character spreadsheets read as a formula (`=`, `+`, `-`, `@`, tab, CR).
 */
export function userText(value: string | null | undefined): string {
  if (value === null || value === undefined || value === "") return "";
  return FORMULA_PREFIXES.includes(value.charAt(0)) ? `'${value}` : value;
}

/**
 * System-generated value (id, number, date, enum, boolean), exported as is.
 * Numbers come as PostgreSQL text (`10.000`), which is also how a Java
 * `BigDecimal` of the column's scale prints.
 */
export function value(raw: string | number | boolean | null | undefined): string {
  return raw === null || raw === undefined ? "" : String(raw);
}

/** A `timestamptz` as Java's `Instant.toString()` (ISO-8601 UTC, fraction in groups of three digits). */
export function instant(raw: string | null | undefined): string {
  return raw === null || raw === undefined ? "" : toInstantJson(raw);
}

const PG_TIME = /^(\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,6}))?$/;

/**
 * A PostgreSQL `time` (`08:00:00`, `08:00:05.5`) as Java's `LocalTime.toString()`:
 * `HH:mm`, seconds only when not zero, fraction in groups of three digits.
 */
export function localTime(raw: string | null | undefined): string {
  if (raw === null || raw === undefined) return "";
  const match = PG_TIME.exec(raw);
  if (!match) throw new Error("Unsupported time format");
  const [, hours, minutes, seconds, fraction = ""] = match;
  const micros = fraction.padEnd(6, "0");
  let text = `${hours}:${minutes}`;
  if (seconds !== "00" || micros !== "000000") {
    text += `:${seconds}`;
    if (micros !== "000000") {
      text += `.${micros.endsWith("000") ? micros.slice(0, 3) : micros}`;
    }
  }
  return text;
}

/** Days of the week from 1 (Monday) to 7 (Sunday), as the API exposes `daysOfWeek`. */
export function daysOfWeek(mask: number): string {
  const days: number[] = [];
  for (let day = 1; day <= 7; day++) {
    if ((mask & (1 << (day - 1))) !== 0) days.push(day);
  }
  return days.join(",");
}

/** A CSV file: BOM, then the rows separated by `;` and ended by CRLF. */
export function csvFile(rows: readonly CsvRow[]): Uint8Array {
  const content = rows.map((row) => `${row.map(quote).join(";")}\r\n`).join("");
  const body = new TextEncoder().encode(content);
  const file = new Uint8Array(UTF8_BOM.length + body.length);
  file.set(UTF8_BOM, 0);
  file.set(body, UTF8_BOM.length);
  return file;
}

/** A ZIP archive (deflate) with the files in the given order. */
export function zipFiles(files: ReadonlyArray<readonly [name: string, content: Uint8Array]>): Uint8Array {
  const entries: Record<string, Uint8Array> = {};
  for (const [name, content] of files) {
    entries[name] = content;
  }
  return zipSync(entries, { level: 6 });
}
