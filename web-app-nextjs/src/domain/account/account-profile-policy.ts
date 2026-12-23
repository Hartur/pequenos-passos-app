import { isJavaBlank, javaTrim } from "./text";
import { INVALID_TIMEZONE, parseZoneId } from "@/domain/time/zone-id";

/** Profile rules shared by registration and profile updates, free of HTTP and persistence. */

export const DEFAULT_TIMEZONE = "UTC";

export const INVALID_DISPLAY_NAME = "INVALID_DISPLAY_NAME";
export { INVALID_TIMEZONE };

export type AccountProfileViolationCode = typeof INVALID_DISPLAY_NAME | typeof INVALID_TIMEZONE;

export class AccountProfileViolation extends Error {
  constructor(readonly code: AccountProfileViolationCode) {
    super(code);
    this.name = "AccountProfileViolation";
  }
}

export interface Profile {
  displayName: string | null;
  timezone: string;
}

/** Timezone for a new account: a missing or blank value falls back to {@link DEFAULT_TIMEZONE}. */
export function timezoneForRegistration(timezone: string | null | undefined): string {
  if (timezone == null || isJavaBlank(timezone)) {
    return DEFAULT_TIMEZONE;
  }
  return parseTimezone(timezone);
}

/**
 * Resolves a partial profile update. A null field keeps the current value; a
 * display name is trimmed and cannot be blank; a timezone, when present, must
 * be a valid zone id.
 */
export function applyProfileUpdate(
  current: Profile,
  requestedDisplayName: string | null | undefined,
  requestedTimezone: string | null | undefined,
): Profile {
  if (requestedDisplayName != null && javaTrim(requestedDisplayName) === "") {
    throw new AccountProfileViolation(INVALID_DISPLAY_NAME);
  }
  const displayName = requestedDisplayName == null ? current.displayName : javaTrim(requestedDisplayName);
  const timezone = requestedTimezone == null ? current.timezone : parseTimezone(requestedTimezone);
  return { displayName, timezone };
}

/**
 * Strict parse with Java `ZoneId.of` semantics: any value that is not a valid
 * zone id, blank included, is rejected; the result is `ZoneId.getId()`.
 */
export function parseTimezone(timezone: string | null | undefined): string {
  const zone = timezone == null ? null : parseZoneId(timezone);
  if (zone === null) {
    throw new AccountProfileViolation(INVALID_TIMEZONE);
  }
  return zone.id;
}
