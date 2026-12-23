import { endOfPeriod, removalDate, renewalStart } from "@/domain/subscription/subscription-period-policy";
import { epochMicrosToDate, type EpochMicros } from "@/server/time/micro-instant";

/**
 * The subscription period rules of `@/domain/subscription` on microsecond
 * instants, the precision the database keeps. The domain functions work on
 * `Date` (milliseconds) and validate the inputs; these helpers keep the
 * sub-millisecond part, so a renewed period starts exactly where the
 * previous one ended, as in Spring.
 */

const MICROS_PER_MILLI = BigInt(1000);
const ZERO = BigInt(0);

function subMillis(micros: EpochMicros): EpochMicros {
  const rest = micros % MICROS_PER_MILLI;
  return rest < ZERO ? rest + MICROS_PER_MILLI : rest;
}

export function endOfPeriodMicros(start: EpochMicros, periodMillis: number): EpochMicros {
  endOfPeriod(epochMicrosToDate(start), periodMillis);
  return start + BigInt(periodMillis) * MICROS_PER_MILLI;
}

/** Start of the renewed period: the previous end, advanced to the period that contains `now`. */
export function renewalStartMicros(previousEnd: EpochMicros, now: EpochMicros, periodMillis: number): EpochMicros {
  renewalStart(epochMicrosToDate(previousEnd), epochMicrosToDate(now), periodMillis);
  const period = BigInt(periodMillis) * MICROS_PER_MILLI;
  const elapsed = now - previousEnd;
  return elapsed < ZERO ? previousEnd : previousEnd + (elapsed / period) * period;
}

/** Three calendar months after the downgrade in UTC, keeping the microseconds. */
export function removalDateMicros(downgradeAt: EpochMicros): EpochMicros {
  const date = removalDate(epochMicrosToDate(downgradeAt));
  return BigInt(date.getTime()) * MICROS_PER_MILLI + subMillis(downgradeAt);
}
