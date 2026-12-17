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

    /**
     * Início do período renovado. O novo período começa exatamente no fim do anterior, para que o horário
     * em que a tarefa agendada roda não desloque os períodos. Se a tarefa ficou parada por mais de um
     * período, avança até o período que contém {@code now}: os períodos já decorridos não são cobrados
     * de novo, e a cobrança vale para um período que ainda tem tempo restante.
     */
    public Instant renewalStart(Instant previousEnd, Instant now, Duration period) {
        Instant start = previousEnd;
        while (!endOfPeriod(start, period).isAfter(now)) {
            start = endOfPeriod(start, period);
        }
        return start;
    }

    public Instant removalDate(Instant downgradeAt) {
        return downgradeAt.atZone(java.time.ZoneOffset.UTC).plusMonths(3).toInstant();
    }
}
