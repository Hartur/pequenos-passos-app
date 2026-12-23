import { parseDuration } from "../time/duration";
import { lengthOfMonth } from "../time/local-date";

/** Default of `SUBSCRIPTION_PERIOD` in the Spring API. */
export const DEFAULT_SUBSCRIPTION_PERIOD = "30d";

/**
 * Reads `SUBSCRIPTION_PERIOD` as the Spring API does (`30d`, `5m`, `PT5M`...),
 * in milliseconds. Throws when the text is invalid or the period is not
 * positive, which in Spring stops the application at startup.
 */
export function parseSubscriptionPeriod(text: string): number {
  const millis = parseDuration(text);
  if (millis === null) throw new RangeError("SUBSCRIPTION_PERIOD inválido.");
  if (millis <= 0) throw new RangeError("SUBSCRIPTION_PERIOD deve ser positivo.");
  return millis;
}

export function endOfPeriod(start: Date, periodMillis: number): Date {
  requirePositivePeriod(periodMillis);
  return validDate(start.getTime() + periodMillis);
}

/**
 * Start of the renewed period. It begins exactly at the end of the previous
 * one, so the time at which the scheduled task runs does not shift periods.
 * If the task was stopped for more than one period, it advances to the period
 * that contains `now`: elapsed periods are not charged again, and the charge
 * covers a period that still has time left. Same result as the Java loop,
 * computed without iterating once per elapsed period.
 */
export function renewalStart(previousEnd: Date, now: Date, periodMillis: number): Date {
  requirePositivePeriod(periodMillis);
  const start = validDate(previousEnd.getTime()).getTime();
  const elapsed = validDate(now.getTime()).getTime() - start;
  const periods = elapsed < 0 ? 0 : Math.floor(elapsed / periodMillis);
  return validDate(start + periods * periodMillis);
}

/** Three calendar months after the downgrade in UTC, clamped to the end of the month (Jan 31 → Apr 30). */
export function removalDate(downgradeAt: Date): Date {
  const source = validDate(downgradeAt.getTime());
  const monthIndex = source.getUTCMonth() + 3;
  const year = source.getUTCFullYear() + Math.floor(monthIndex / 12);
  const month = (monthIndex % 12) + 1;
  const day = Math.min(source.getUTCDate(), lengthOfMonth(year, month));
  const result = new Date(source.getTime());
  result.setUTCFullYear(year, month - 1, day);
  return validDate(result.getTime());
}

function requirePositivePeriod(periodMillis: number): void {
  if (!Number.isSafeInteger(periodMillis) || periodMillis <= 0) {
    throw new RangeError("O período da assinatura deve ser positivo.");
  }
}

function validDate(millis: number): Date {
  const date = new Date(millis);
  if (Number.isNaN(date.getTime())) throw new RangeError("Instante inválido.");
  return date;
}
