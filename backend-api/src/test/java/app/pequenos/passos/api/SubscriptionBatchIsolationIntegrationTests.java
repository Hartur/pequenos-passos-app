package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.subscription.PaymentGateway;
import app.pequenos.passos.api.subscription.SubscriptionRepository;
import app.pequenos.passos.api.subscription.SubscriptionService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@TestPropertySource(properties = {
        "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "subscription.period=30d"
})
class SubscriptionBatchIsolationIntegrationTests {
    @Autowired AuthService authService;
    @Autowired SubscriptionService subscriptionService;
    @Autowired SubscriptionRepository subscriptionRepository;
    @Autowired UserAccountRepository accountRepository;
    @MockitoSpyBean PaymentGateway paymentGateway;

    @Test
    void failureOnOneSubscriptionIsRolledBackWithoutBlockingTheOthers() {
        UUID failingAccountId = createAccount();
        UUID healthyAccountId = createAccount();
        var failing = subscriptionService.subscribe(failingAccountId);
        var healthy = subscriptionService.subscribe(healthyAccountId);
        Instant failingEnd = subscriptionRepository.findById(failing.id()).orElseThrow().getPeriodEndAt();
        Instant healthyEnd = subscriptionRepository.findById(healthy.id()).orElseThrow().getPeriodEndAt();
        // Due subscriptions are processed in period-end order, so the failing one comes first.
        assertThat(failingEnd).isBeforeOrEqualTo(healthyEnd);
        doThrow(new IllegalStateException("provedor indisponível"))
                .when(paymentGateway).approvePremiumSubscription(failingAccountId);

        int processed = subscriptionService.processDueSubscriptions(healthyEnd.plusSeconds(1));

        // Other tests share the database, so only a lower bound can be asserted on the total.
        assertThat(processed).isGreaterThanOrEqualTo(1);
        var renewed = subscriptionRepository.findById(healthy.id()).orElseThrow();
        assertThat(renewed.getStatus().name()).isEqualTo("ACTIVE");
        assertThat(renewed.getPeriodStartAt()).isEqualTo(healthyEnd);
        var untouched = subscriptionRepository.findById(failing.id()).orElseThrow();
        assertThat(untouched.getStatus().name()).isEqualTo("ACTIVE");
        assertThat(untouched.getPeriodEndAt()).isEqualTo(failingEnd);
        assertThat(accountRepository.findById(failingAccountId).orElseThrow().getPlan()).isEqualTo(AccountPlan.PREMIUM);
        assertThat(accountRepository.findById(healthyAccountId).orElseThrow().getPlan()).isEqualTo(AccountPlan.PREMIUM);
    }

    private UUID createAccount() {
        String email = UUID.randomUUID() + "@example.com";
        authService.register(email, "SufficientPass123", null, null);
        return accountRepository.findByEmail(email).orElseThrow().getId();
    }
}
