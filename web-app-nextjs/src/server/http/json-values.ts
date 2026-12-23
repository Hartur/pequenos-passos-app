import { z } from "zod";
import { javaTrim } from "@/domain/account/text";
import { parseLocalDate, type LocalDate } from "@/domain/time/local-date";
import { parseJsonInstant, type EpochMicros } from "@/server/time/micro-instant";

/**
 * Zod schemas for the non-text field types of the request records (UUID,
 * dates, times, instants, decimals, integers, enums, integer lists), binding
 * JSON as Jackson does in the Spring API. A value Jackson cannot bind (a
 * malformed date, `"abc"` for a number, an unknown enum constant, an object
 * where a scalar is expected) produces an `invalid_type` issue, which
 * `readJsonBody` answers as `HTTP_400`. Absent and `null` fields bind to
 * `null`; rules (`@NotNull`, `@DecimalMin`...) are added with `.refine`, which
 * answers `VALIDATION_FAILED`, as Bean Validation does.
 */

const UNBINDABLE = Symbol("unbindable");
type Converted<T> = T | null | typeof UNBINDABLE;

function bound<T>(expected: "string" | "number" | "array", convert: (value: unknown) => Converted<T>) {
  return z.unknown().optional().transform((value: unknown, context): T | null => {
    if (value === undefined || value === null) {
      return null;
    }
    const result = convert(value);
    if (result === UNBINDABLE) {
      context.addIssue({ code: "invalid_type", expected, input: value });
      return z.NEVER;
    }
    return result;
  });
}

/** Jackson trims text bound to scalar types and treats empty text as `null`. */
function scalarText(value: unknown): string | null | typeof UNBINDABLE {
  if (typeof value !== "string") {
    return UNBINDABLE;
  }
  const text = javaTrim(value);
  return text === "" ? null : text;
}

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Whether the text is a UUID in its canonical 8-4-4-4-12 form, of any version. */
export function isUuid(value: string): boolean {
  return UUID_PATTERN.test(value);
}

/** A `java.util.UUID`, lowercased. */
export function jsonUuid() {
  return bound<string>("string", (value) => {
    const text = scalarText(value);
    if (text === null || text === UNBINDABLE) return text;
    return isUuid(text) ? text.toLowerCase() : UNBINDABLE;
  });
}

/** A `java.time.LocalDate` (`YYYY-MM-DD`). */
export function jsonLocalDate() {
  return bound<LocalDate>("string", (value) => {
    const text = scalarText(value);
    if (text === null || text === UNBINDABLE) return text;
    return parseLocalDate(text) ?? UNBINDABLE;
  });
}

const LOCAL_TIME = /^(\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,9}))?)?$/;

/**
 * A `java.time.LocalTime` (`HH:mm`, `HH:mm:ss` or with a fraction), returned
 * in the ISO form Jackson writes and PostgreSQL prints (`08:00:00`,
 * `08:00:00.5`), so stored and requested values compare as text.
 */
export function jsonLocalTime() {
  return bound<string>("string", (value) => {
    const text = scalarText(value);
    if (text === null || text === UNBINDABLE) return text;
    const match = LOCAL_TIME.exec(text);
    if (!match || Number(match[1]) > 23 || Number(match[2]) > 59 || Number(match[3] ?? 0) > 59) {
      return UNBINDABLE;
    }
    const fraction = (match[4] ?? "").slice(0, 6).replace(/0+$/, "");
    return `${match[1]}:${match[2]}:${match[3] ?? "00"}${fraction === "" ? "" : `.${fraction}`}`;
  });
}

/** A `java.time.Instant`, as microseconds since the epoch. */
export function jsonInstant() {
  return bound<EpochMicros>("string", (value) => {
    if (typeof value === "string") {
      const text = scalarText(value);
      if (text === null || text === UNBINDABLE) return text;
      return parseJsonInstant(text) ?? UNBINDABLE;
    }
    return parseJsonInstant(value) ?? UNBINDABLE;
  });
}

/**
 * Plain or scientific decimal text. Each alternative consumes a distinct
 * prefix (digits, then an optional fraction), so matching is linear; the
 * earlier `\d+\.?\d*` let two quantifiers share the same digits and
 * backtracked quadratically on long digit runs.
 */
const DECIMAL_TEXT = /^[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?$/;

/**
 * Jackson's `StreamReadConstraints.DEFAULT_MAX_NUM_LEN`: longer numeric text
 * fails to bind (`HTTP_400` in Spring). Checked before any pattern runs.
 */
export const MAX_DECIMAL_TEXT_LENGTH = 1000;

/** Whether the text has the shape of a decimal number (no length limit; see `parseDecimal`). */
export function isDecimalText(text: string): boolean {
  return DECIMAL_TEXT.test(text);
}

/**
 * A decimal number. `text` is plain notation without trailing zeros, for a
 * `numeric` parameter; the digit counts are those of the `BigDecimal` Jackson
 * builds from the input (its precision and scale, trailing zeros included),
 * which is what Hibernate's `@Digits` checks.
 */
export interface Decimal {
  /** Plain text such as `10`, `1.5` or `-0.001`. */
  readonly text: string;
  /** `precision - scale`: digits before the decimal point (zero or less for values below 1). */
  readonly integerDigits: number;
  /** `max(scale, 0)`: digits after the decimal point as written (`1.50` has 2). */
  readonly fractionDigits: number;
  readonly value: number;
}

/** Parses decimal text (plain or scientific) exactly, without going through a binary float. */
export function parseDecimal(text: string): Decimal | null {
  if (text.length > MAX_DECIMAL_TEXT_LENGTH || !isDecimalText(text)) {
    return null;
  }
  const negative = text.startsWith("-");
  const unsigned = text.replace(/^[+-]/, "");
  const [mantissa, exponentText = "0"] = unsigned.split(/[eE]/);
  const exponent = Number(exponentText);
  if (!Number.isSafeInteger(exponent) || Math.abs(exponent) > 1000) {
    return null;
  }
  const [whole, fraction = ""] = mantissa.split(".");
  const unscaled = `${whole}${fraction}`.replace(/^0+/, "");
  const scale = fraction.length - exponent;
  // BigDecimal precision: digits of the unscaled value (1 for zero).
  const precision = Math.max(unscaled.length, 1);
  const integerDigits = precision - scale;
  const fractionDigits = Math.max(scale, 0);
  if (unscaled === "") {
    return { text: "0", integerDigits, fractionDigits, value: 0 };
  }
  const digits = unscaled.replace(/0+$/, "");
  const strippedScale = scale - (unscaled.length - digits.length);
  let plain: string;
  if (strippedScale <= 0) {
    plain = digits + "0".repeat(-strippedScale);
  } else if (strippedScale >= digits.length) {
    plain = `0.${"0".repeat(strippedScale - digits.length)}${digits}`;
  } else {
    plain = `${digits.slice(0, digits.length - strippedScale)}.${digits.slice(digits.length - strippedScale)}`;
  }
  const signed = negative ? `-${plain}` : plain;
  return { text: signed, integerDigits, fractionDigits, value: Number(signed) };
}

/**
 * A `java.math.BigDecimal`: a JSON number or numeric text. A JSON number has
 * already lost its written form (`1.50` arrives as `1.5`), so trailing zeros
 * of JSON numbers do not count in `@Digits`; in text they do, as in Spring.
 */
export function jsonDecimal() {
  return bound<Decimal>("number", (value) => {
    if (typeof value === "number") {
      return Number.isFinite(value) ? (parseDecimal(String(value)) ?? UNBINDABLE) : UNBINDABLE;
    }
    const text = scalarText(value);
    if (text === null || text === UNBINDABLE) return text;
    return parseDecimal(text) ?? UNBINDABLE;
  });
}

/** `@Digits(integer, fraction)` on a nullable decimal. */
export function hasDigits(value: Decimal | null, integer: number, fraction: number): boolean {
  return value === null || (value.integerDigits <= integer && value.fractionDigits <= fraction);
}

const INTEGER_TEXT = /^[+-]?\d+$/;
const INT_MIN = -2_147_483_648;
const INT_MAX = 2_147_483_647;

function integerConverter(min: number, max: number) {
  return (value: unknown): Converted<number> => {
    let number: number;
    if (typeof value === "number") {
      // ACCEPT_FLOAT_AS_INT: Jackson truncates a fraction.
      number = Math.trunc(value);
    } else {
      const text = scalarText(value);
      if (text === null || text === UNBINDABLE) return text;
      if (!INTEGER_TEXT.test(text)) return UNBINDABLE;
      number = Number(text);
    }
    return Number.isSafeInteger(number) && number >= min && number <= max ? number : UNBINDABLE;
  };
}

/** A Java `Integer`. */
export function jsonInteger() {
  return bound<number>("number", integerConverter(INT_MIN, INT_MAX));
}

/** A Java `Long`, limited to the integers JavaScript represents exactly. */
export function jsonLong() {
  return bound<number>("number", integerConverter(Number.MIN_SAFE_INTEGER, Number.MAX_SAFE_INTEGER));
}

/** A Java enum: the exact constant name or, as Jackson allows by default, its index. */
export function jsonEnum<const T extends string>(values: readonly T[]) {
  return bound<T>("string", (value) => {
    if (typeof value === "string") {
      return (values as readonly string[]).includes(value) ? (value as T) : UNBINDABLE;
    }
    if (typeof value === "number" && Number.isInteger(value) && value >= 0 && value < values.length) {
      return values[value];
    }
    return UNBINDABLE;
  });
}

/** A `List<Integer>`; elements may be `null`, as Jackson binds them. */
export function jsonIntegerList() {
  const element = integerConverter(INT_MIN, INT_MAX);
  return bound<(number | null)[]>("array", (value) => {
    if (!Array.isArray(value)) {
      return UNBINDABLE;
    }
    const result: (number | null)[] = [];
    for (const item of value) {
      if (item === null) {
        result.push(null);
        continue;
      }
      const converted = element(item);
      if (converted === UNBINDABLE) return UNBINDABLE;
      result.push(converted);
    }
    return result;
  });
}

/** `@NotNull`: a missing or null value breaks the rule (`VALIDATION_FAILED`). */
export function required<T>(schema: z.ZodType<T | null>) {
  return schema.transform((value, context): T => {
    if (value === null) {
      context.addIssue({ code: "custom", message: "must not be null", input: value });
      return z.NEVER;
    }
    return value;
  });
}
