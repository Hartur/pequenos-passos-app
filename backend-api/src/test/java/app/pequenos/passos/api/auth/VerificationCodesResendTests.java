package app.pequenos.passos.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class VerificationCodesResendTests {
    private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");

    @Test
    void firstCodeNeedsNoWait() {
        assertThat(VerificationCodes.resendAllowed(List.of(), NOW)).isTrue();
    }

    @Test
    void waitGrowsWithEachCodeAndStaysAtTenMinutes() {
        assertWait(Duration.ofSeconds(30), 1);
        assertWait(Duration.ofMinutes(1), 2);
        assertWait(Duration.ofMinutes(5), 3);
        assertWait(Duration.ofMinutes(10), 4);
        assertWait(Duration.ofMinutes(10), 7);
    }

    @Test
    void sequenceRestartsWhenTheLastCodeIsOlderThanFiveHours() {
        List<Instant> old = codes(NOW.minus(Duration.ofHours(5)).minusSeconds(31), 4);
        assertThat(VerificationCodes.resendAllowed(old, NOW)).isTrue();
        // The code sent after the pause starts over: only 30 seconds until the next one.
        List<Instant> restarted = new ArrayList<>(old);
        restarted.addFirst(NOW.minusSeconds(30));
        assertThat(VerificationCodes.resendAllowed(restarted, NOW)).isTrue();
    }

    private static void assertWait(Duration wait, int sent) {
        assertThat(VerificationCodes.resendAllowed(codes(NOW.minus(wait).plusMillis(1), sent), NOW)).as("before " + wait).isFalse();
        assertThat(VerificationCodes.resendAllowed(codes(NOW.minus(wait), sent), NOW)).as("after " + wait).isTrue();
    }

    /** Issue times, latest first, one hour apart. */
    private static List<Instant> codes(Instant latest, int count) {
        List<Instant> issued = new ArrayList<>();
        for (int i = 0; i < count; i++) issued.add(latest.minus(Duration.ofHours(i)));
        return issued;
    }
}
