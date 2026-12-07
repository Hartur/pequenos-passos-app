package app.pequenos.passos.api.subscription;

import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SubscriptionScheduler {
    private final SubscriptionService subscriptionService;

    public SubscriptionScheduler(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @Scheduled(cron = "${subscription.process-cron:0 0 * * * *}")
    public void processDueSubscriptions() {
        subscriptionService.processDueSubscriptions(Instant.now());
    }

    @Scheduled(cron = "${subscription.removal-cron:0 30 2 * * *}")
    public void removeDowngradedHabits() {
        subscriptionService.processDueRemovals(Instant.now());
    }
}
