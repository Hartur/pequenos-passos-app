package app.pequenos.passos.api.domain.subscription;

import java.time.Duration;
import java.time.Instant;

public final class SubscriptionPeriodPolicy {
    public Instant endOfPeriod(Instant start, Duration period) {
        if (period == null || period.isZero() || period.isNegative()) {
            throw new IllegalArgumentException("O período da assinatura deve ser positivo.");
        }
        return start.plus(period);
    }

    public Instant removalDate(Instant downgradeAt) {
        return downgradeAt.atZone(java.time.ZoneOffset.UTC).plusMonths(3).toInstant();
    }
}
