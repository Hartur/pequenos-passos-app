package app.pequenos.passos.api.domain.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SubscriptionPeriodPolicyTests {
    private final SubscriptionPeriodPolicy policy = new SubscriptionPeriodPolicy();

    @Test
    void calculatesConfigurablePeriodEnd() {
        Instant start = Instant.parse("2026-12-01T10:00:00Z");

        assertThat(policy.endOfPeriod(start, Duration.ofMinutes(5)))
                .isEqualTo(Instant.parse("2026-12-01T10:05:00Z"));
    }

    @Test
    void renewalStartsAtPreviousPeriodEndRegardlessOfSchedulerDelay() {
        Instant previousEnd = Instant.parse("2026-12-01T10:00:00Z");

        assertThat(policy.renewalStart(previousEnd, Instant.parse("2026-12-01T10:59:00Z"), Duration.ofDays(30)))
                .isEqualTo(previousEnd);
    }

    @Test
    void renewalAfterSeveralMissedPeriodsCatchesUpToThePeriodContainingNow() {
        Instant previousEnd = Instant.parse("2026-12-01T10:00:00Z");

        assertThat(policy.renewalStart(previousEnd, Instant.parse("2027-02-05T00:00:00Z"), Duration.ofDays(30)))
                .isEqualTo(Instant.parse("2027-01-30T10:00:00Z"));
    }

    @Test
    void renewalAtExactPeriodBoundaryStartsTheNextPeriod() {
        Instant previousEnd = Instant.parse("2026-12-01T10:00:00Z");

        assertThat(policy.renewalStart(previousEnd, previousEnd, Duration.ofDays(30))).isEqualTo(previousEnd);
        assertThat(policy.renewalStart(previousEnd, Instant.parse("2026-12-31T10:00:00Z"), Duration.ofDays(30)))
                .isEqualTo(Instant.parse("2026-12-31T10:00:00Z"));
    }

    @Test
    void schedulesRemovalThreeCalendarMonthsAfterDowngrade() {
        assertThat(policy.removalDate(Instant.parse("2026-01-31T12:00:00Z")))
                .isEqualTo(Instant.parse("2026-04-30T12:00:00Z"));
    }

    @Test
    void rejectsNonPositivePeriods() {
        assertThatThrownBy(() -> policy.endOfPeriod(Instant.now(), Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
