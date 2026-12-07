package app.pequenos.passos.api.subscription;

import java.util.UUID;

public interface PaymentGateway {
    PaymentApproval approvePremiumSubscription(UUID accountId);

    record PaymentApproval(boolean approved, String provider) { }
}
