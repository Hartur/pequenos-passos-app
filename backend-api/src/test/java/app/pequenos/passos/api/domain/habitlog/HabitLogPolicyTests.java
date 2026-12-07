package app.pequenos.passos.api.domain.habitlog;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class HabitLogPolicyTests {
    private final HabitLogPolicy policy = new HabitLogPolicy();

    @Test
    void allowsTodayAndOneDayTolerance() {
        LocalDate today = LocalDate.of(2026, 12, 4);
        assertThatCode(() -> policy.requireAllowedActivityDate(today, today)).doesNotThrowAnyException();
        assertThatCode(() -> policy.requireAllowedActivityDate(today.plusDays(1), today)).doesNotThrowAnyException();
    }

    @Test
    void rejectsDatesMoreThanOneDayInFuture() {
        LocalDate today = LocalDate.of(2026, 12, 4);
        assertThatThrownBy(() -> policy.requireAllowedActivityDate(today.plusDays(2), today))
                .isInstanceOf(HabitLogPolicy.InvalidHabitLogDateException.class);
    }
}
