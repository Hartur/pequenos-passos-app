package app.pequenos.passos.api.subscription;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "payment.provider", havingValue = "simulated", matchIfMissing = true)
public class SimulatedPaymentGateway implements PaymentGateway {
    @Override
    public PaymentApproval approvePremiumSubscription(UUID accountId) {
        return new PaymentApproval(true, "simulated");
    }
}
