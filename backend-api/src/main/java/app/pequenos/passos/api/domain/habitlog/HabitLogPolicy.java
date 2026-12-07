package app.pequenos.passos.api.domain.habitlog;

import java.time.LocalDate;

public final class HabitLogPolicy {
    public void requireAllowedActivityDate(LocalDate activityDate, LocalDate today) {
        if (activityDate.isAfter(today.plusDays(1))) {
            throw new InvalidHabitLogDateException();
        }
    }

    public static final class InvalidHabitLogDateException extends RuntimeException {
        public InvalidHabitLogDateException() {
            super("O registro não pode ter uma data futura além de um dia de tolerância.");
        }
    }
}
