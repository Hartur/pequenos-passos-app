import { isAfter, plusDays, type LocalDate } from "../time/local-date";
import { localDateAt, zoneOffsetOfTotalSeconds, type ZoneId } from "../time/zone-id";

/** Problem Details `code` the API returns for an activity date beyond the tolerance. */
export const LOG_DATE_TOO_FAR_IN_FUTURE = "LOG_DATE_TOO_FAR_IN_FUTURE";

/** UTC+14 (Line Islands) is the first place on Earth to reach a new calendar date. */
export const LATEST_OFFSET_ON_EARTH: ZoneId = zoneOffsetOfTotalSeconds(14 * 3600);

/** Thrown for an activity date beyond the tolerance; the message is the Problem Details `detail`. */
export class InvalidHabitLogDateError extends Error {
  constructor() {
    super("O registro não pode ter uma data futura além de um dia de tolerância.");
    this.name = "InvalidHabitLogDateError";
  }
}

/**
 * Rejects activity dates more than one day after "today" in the time zone sent
 * by the client. The client zone is honoured (travelling users, offline
 * queues), but "today" is never later than the current date at UTC+14, so
 * offsets that no real place uses (up to +18:00) cannot widen the tolerance.
 */
export function requireAllowedActivityDate(activityDate: LocalDate, now: Date, zone: ZoneId): void {
  const requestedToday = localDateAt(now, zone);
  const latestToday = localDateAt(now, LATEST_OFFSET_ON_EARTH);
  const today = isAfter(requestedToday, latestToday) ? latestToday : requestedToday;
  if (isAfter(activityDate, plusDays(today, 1))) {
    throw new InvalidHabitLogDateError();
  }
}

/** The declaration moment sent by the client, never later than the server's current time. */
export function resolveDeclaredAt(clientDeclaredAt: Date | null | undefined, now: Date): Date {
  return clientDeclaredAt == null || clientDeclaredAt.getTime() > now.getTime() ? now : clientDeclaredAt;
}

/** A log may be created on an archived habit only if it was declared up to the archiving moment. */
export function allowsNewLogOnArchivedHabit(declaredAt: Date, archivedAt: Date): boolean {
  return !(declaredAt.getTime() > archivedAt.getTime());
}
