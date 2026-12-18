package app.pequenos.passos.api.domain.habitlog;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

public final class HabitLogPolicy {
    /** UTC+14 (Line Islands) is the first place on Earth to reach a new calendar date. */
    static final ZoneOffset LATEST_OFFSET_ON_EARTH = ZoneOffset.ofHours(14);

    /**
     * Rejects activity dates more than one day after "today" in the timezone sent by the client.
     * The client timezone is honoured (travelling users, offline queues), but "today" is never later than the
     * current date at UTC+14, so offsets accepted by {@link ZoneId} that no real place uses (up to +18:00) cannot
     * widen the tolerance.
     */
    public void requireAllowedActivityDate(LocalDate activityDate, Instant now, ZoneId zone) {
        LocalDate requestedToday = LocalDate.ofInstant(now, zone);
        LocalDate latestToday = LocalDate.ofInstant(now, LATEST_OFFSET_ON_EARTH);
        LocalDate today = requestedToday.isAfter(latestToday) ? latestToday : requestedToday;
        if (activityDate.isAfter(today.plusDays(1))) {
            throw new InvalidHabitLogDateException();
        }
    }

    /** The declaration moment sent by the client, never later than the server's current time. */
    public Instant resolveDeclaredAt(Instant clientDeclaredAt, Instant now) {
        return clientDeclaredAt == null || clientDeclaredAt.isAfter(now) ? now : clientDeclaredAt;
    }

    /** A log may be created on an archived habit only if it was declared up to the archiving moment. */
    public boolean allowsNewLogOnArchivedHabit(Instant declaredAt, Instant archivedAt) {
        return !declaredAt.isAfter(archivedAt);
    }

    public static final class InvalidHabitLogDateException extends RuntimeException {
        public InvalidHabitLogDateException() {
            super("O registro não pode ter uma data futura além de um dia de tolerância.");
        }
    }
}
