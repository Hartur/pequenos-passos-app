package app.pequenos.passos.api.subscription;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PaymentProviderStartupLogger {
    private static final Logger logger = LoggerFactory.getLogger(PaymentProviderStartupLogger.class);

    private final String provider;

    public PaymentProviderStartupLogger(@Value("${payment.provider:simulated}") String provider) {
        this.provider = provider;
    }

    @PostConstruct
    void logActiveProvider() {
        logger.info("Provedor de pagamento ativo: {}", provider);
    }
}
