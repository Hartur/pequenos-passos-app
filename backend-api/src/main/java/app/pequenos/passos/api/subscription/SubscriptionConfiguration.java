package app.pequenos.passos.api.subscription;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class SubscriptionConfiguration {
    @Bean
    Duration subscriptionPeriod(@Value("${subscription.period:30d}") Duration period) {
        if (period.isZero() || period.isNegative()) {
            throw new IllegalStateException("SUBSCRIPTION_PERIOD deve ser positivo.");
        }
        return period;
    }
}
