import { JAVA_REGION_ZONE_IDS } from "./java-zone-ids";
import { formatLocalDate, localDateAtOffset, type LocalDate } from "./local-date";

/** Error code the API returns for a time zone that `ZoneId.of` would reject. */
export const INVALID_TIMEZONE = "INVALID_TIMEZONE";

/**
 * Time zone accepted by the Spring API, the counterpart of `java.time.ZoneId`.
 * `id` is what `ZoneId.getId()` returns (offsets normalized, region ids kept as
 * sent). Fixed offsets, including `UTC+03:00` style ids, are computed with
 * arithmetic; regions use the `Intl` time zone database.
 */
export type ZoneId =
  | { readonly kind: "offset"; readonly id: string; readonly totalSeconds: number }
  | { readonly kind: "region"; readonly id: string };

const MAX_OFFSET_SECONDS = 18 * 3600;
const REGION_ID_PATTERN = /^[A-Za-z][A-Za-z0-9~/._+-]+$/;

export const UTC: ZoneId = Object.freeze({ kind: "offset", id: "Z", totalSeconds: 0 });

/** Fixed offset from UTC in seconds, like `ZoneOffset.ofTotalSeconds`. */
export function zoneOffsetOfTotalSeconds(totalSeconds: number): ZoneId {
  if (!Number.isInteger(totalSeconds) || Math.abs(totalSeconds) > MAX_OFFSET_SECONDS) {
    throw new RangeError("Deslocamento de fuso inválido.");
  }
  return Object.freeze({ kind: "offset", id: offsetId(totalSeconds), totalSeconds });
}

/**
 * Parses a time zone exactly as `ZoneId.of(text)` does in the Spring API:
 * `Z`, `±H`, `±HH`, `±HH:MM`, `±HHMM`, `±HH:MM:SS`, `±HHMMSS` up to ±18:00;
 * `UTC`, `GMT` and `UT` alone or followed by one of those offsets; or a region
 * id present in the JDK time zone database (case-sensitive). Returns `null`
 * when Java would throw `DateTimeException`.
 */
export function parseZoneId(text: string): ZoneId | null {
  if (typeof text !== "string") return null;
  if (text.length <= 1 || text.startsWith("+") || text.startsWith("-")) {
    const seconds = parseOffsetSeconds(text);
    return seconds === null ? null : zoneOffsetOfTotalSeconds(seconds);
  }
  if (text.startsWith("UTC") || text.startsWith("GMT")) return parseWithPrefix(text, 3);
  if (text.startsWith("UT")) return parseWithPrefix(text, 2);
  return parseRegion(text);
}

/** Date of the instant in the zone, like `LocalDate.ofInstant(instant, zone)`. */
export function localDateAt(instant: Date, zone: ZoneId): LocalDate {
  if (zone.kind === "offset") return localDateAtOffset(instant, zone.totalSeconds);
  if (!Number.isFinite(instant.getTime())) throw new RangeError("Instante inválido.");
  const parts = regionFormatter(zone.id).formatToParts(instant);
  const value = (type: Intl.DateTimeFormatPartTypes) =>
    Number(parts.find((part) => part.type === type)?.value);
  return formatLocalDate(value("year"), value("month"), value("day"));
}

function parseWithPrefix(text: string, prefixLength: number): ZoneId | null {
  const prefix = text.slice(0, prefixLength);
  if (text.length === prefixLength) {
    return Object.freeze({ kind: "offset", id: prefix, totalSeconds: 0 });
  }
  const sign = text.charAt(prefixLength);
  if (sign !== "+" && sign !== "-") return parseRegion(text);
  const seconds = parseOffsetSeconds(text.slice(prefixLength));
  if (seconds === null) return null;
  const id = seconds === 0 ? prefix : prefix + offsetId(seconds);
  return Object.freeze({ kind: "offset", id, totalSeconds: seconds });
}

function parseRegion(text: string): ZoneId | null {
  if (!REGION_ID_PATTERN.test(text) || !JAVA_REGION_ZONE_IDS.has(text)) return null;
  try {
    regionFormatter(text);
  } catch {
    return null;
  }
  return Object.freeze({ kind: "region", id: text });
}

/** Port of `ZoneOffset.of(String)`: total seconds, or `null` when invalid. */
function parseOffsetSeconds(text: string): number | null {
  if (text === "Z") return 0;
  let id = text;
  let hours: number | null;
  let minutes: number | null = 0;
  let seconds: number | null = 0;
  switch (id.length) {
    case 2:
      id = id.charAt(0) + "0" + id.charAt(1);
    // falls through
    case 3:
      hours = twoDigits(id, 1, false);
      break;
    case 5:
      hours = twoDigits(id, 1, false);
      minutes = twoDigits(id, 3, false);
      break;
    case 6:
      hours = twoDigits(id, 1, false);
      minutes = twoDigits(id, 4, true);
      break;
    case 7:
      hours = twoDigits(id, 1, false);
      minutes = twoDigits(id, 3, false);
      seconds = twoDigits(id, 5, false);
      break;
    case 9:
      hours = twoDigits(id, 1, false);
      minutes = twoDigits(id, 4, true);
      seconds = twoDigits(id, 7, true);
      break;
    default:
      return null;
  }
  if (hours === null || minutes === null || seconds === null) return null;
  const sign = id.charAt(0);
  if (sign !== "+" && sign !== "-") return null;
  if (hours > 18 || minutes > 59 || seconds > 59) return null;
  if (hours === 18 && (minutes !== 0 || seconds !== 0)) return null;
  const total = hours * 3600 + minutes * 60 + seconds;
  return sign === "-" ? -total || 0 : total;
}

function twoDigits(text: string, position: number, precededByColon: boolean): number | null {
  if (precededByColon && text.charAt(position - 1) !== ":") return null;
  const tens = text.charCodeAt(position) - 48;
  const units = text.charCodeAt(position + 1) - 48;
  if (!(tens >= 0 && tens <= 9 && units >= 0 && units <= 9)) return null;
  return tens * 10 + units;
}

/** Like `ZoneOffset.getId()`: `Z`, `±HH:MM` or `±HH:MM:SS`. */
function offsetId(totalSeconds: number): string {
  if (totalSeconds === 0) return "Z";
  const absolute = Math.abs(totalSeconds);
  const pad = (value: number) => String(value).padStart(2, "0");
  const hours = Math.floor(absolute / 3600);
  const minutes = Math.floor(absolute / 60) % 60;
  const seconds = absolute % 60;
  return (
    (totalSeconds < 0 ? "-" : "+") +
    pad(hours) +
    ":" +
    pad(minutes) +
    (seconds === 0 ? "" : ":" + pad(seconds))
  );
}

const formatters = new Map<string, Intl.DateTimeFormat>();

/** Cached per zone; the cache is bounded because only ids of the JDK list reach it. */
function regionFormatter(zoneId: string): Intl.DateTimeFormat {
  let formatter = formatters.get(zoneId);
  if (!formatter) {
    formatter = new Intl.DateTimeFormat("en-US", {
      timeZone: zoneId,
      calendar: "iso8601",
      numberingSystem: "latn",
      year: "numeric",
      month: "numeric",
      day: "numeric",
    });
    formatters.set(zoneId, formatter);
  }
  return formatter;
}
