package app.pequenos.passos.api.domain.habitlog;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class HabitLogPolicyTests {
    private final HabitLogPolicy policy = new HabitLogPolicy();

    @Test
    void allowsTodayAndOneDayTolerance() {
        Instant now = Instant.parse("2026-12-04T12:00:00Z");
        LocalDate today = LocalDate.of(2026, 12, 4);
        assertThatCode(() -> policy.requireAllowedActivityDate(today, now, ZoneOffset.UTC)).doesNotThrowAnyException();
        assertThatCode(() -> policy.requireAllowedActivityDate(today.plusDays(1), now, ZoneOffset.UTC))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsDatesMoreThanOneDayInFuture() {
        Instant now = Instant.parse("2026-12-04T12:00:00Z");
        assertThatThrownBy(() -> policy.requireAllowedActivityDate(LocalDate.of(2026, 12, 6), now, ZoneOffset.UTC))
                .isInstanceOf(HabitLogPolicy.InvalidHabitLogDateException.class);
    }

    @Test
    void usesTheRequestTimezoneSoTravellersAheadOfTheAccountCanLogTheirLocalDay() {
        // 10:30 UTC on Dec 4 is already Dec 5 in Kiritimati (UTC+14).
        Instant now = Instant.parse("2026-12-04T10:30:00Z");
        ZoneId kiritimati = ZoneId.of("Pacific/Kiritimati");
        assertThatCode(() -> policy.requireAllowedActivityDate(LocalDate.of(2026, 12, 6), now, kiritimati))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.requireAllowedActivityDate(LocalDate.of(2026, 12, 7), now, kiritimati))
                .isInstanceOf(HabitLogPolicy.InvalidHabitLogDateException.class);
    }

    @Test
    void neverLetsTodayBeLaterThanTheLatestDateOnEarth() {
        // At 08:00 UTC, +18:00 is already Dec 5, while UTC+14 is still Dec 4.
        Instant now = Instant.parse("2026-12-04T08:00:00Z");
        ZoneId impossibleOffset = ZoneOffset.ofHours(18);
        assertThatCode(() -> policy.requireAllowedActivityDate(LocalDate.of(2026, 12, 5), now, impossibleOffset))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.requireAllowedActivityDate(LocalDate.of(2026, 12, 6), now, impossibleOffset))
                .isInstanceOf(HabitLogPolicy.InvalidHabitLogDateException.class);
    }

    @Test
    void keepsTheRequestDateWhenItIsBehindUtcPlus14() {
        Instant now = Instant.parse("2026-12-04T23:30:00Z");
        ZoneId honolulu = ZoneId.of("Pacific/Honolulu");
        // Honolulu is on Dec 4 (13:30), so Dec 6 is two days ahead and stays rejected.
        assertThatThrownBy(() -> policy.requireAllowedActivityDate(LocalDate.of(2026, 12, 6), now, honolulu))
                .isInstanceOf(HabitLogPolicy.InvalidHabitLogDateException.class);
        assertThatCode(() -> policy.requireAllowedActivityDate(LocalDate.of(2026, 12, 5), now, honolulu))
                .doesNotThrowAnyException();
    }

    @Test
    void declaredAtFromTheClientIsKeptUnlessItIsInTheFuture() {
        Instant now = Instant.parse("2026-12-04T12:00:00Z");
        Instant past = Instant.parse("2026-12-03T08:00:00Z");
        org.assertj.core.api.Assertions.assertThat(policy.resolveDeclaredAt(past, now)).isEqualTo(past);
        org.assertj.core.api.Assertions.assertThat(policy.resolveDeclaredAt(now.plusSeconds(60), now)).isEqualTo(now);
        org.assertj.core.api.Assertions.assertThat(policy.resolveDeclaredAt(null, now)).isEqualTo(now);
    }

    @Test
    void newLogOnArchivedHabitIsAllowedOnlyWhenDeclaredUpToTheArchiving() {
        Instant archivedAt = Instant.parse("2026-12-04T12:00:00Z");
        org.assertj.core.api.Assertions.assertThat(policy.allowsNewLogOnArchivedHabit(archivedAt.minusSeconds(1), archivedAt)).isTrue();
        org.assertj.core.api.Assertions.assertThat(policy.allowsNewLogOnArchivedHabit(archivedAt, archivedAt)).isTrue();
        org.assertj.core.api.Assertions.assertThat(policy.allowsNewLogOnArchivedHabit(archivedAt.plusSeconds(1), archivedAt)).isFalse();
    }
}
