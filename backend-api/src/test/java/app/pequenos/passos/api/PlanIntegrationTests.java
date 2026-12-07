package app.pequenos.passos.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.plan.PlanLimitService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class PlanIntegrationTests {
    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;
    @Autowired PlanLimitService planLimitService;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired MockMvc mockMvc;

    @Test
    void newAccountUsesFreePlanAndEndpointReturnsZeroCurrentUsage() throws Exception {
        var session = authService.register("plan@example.com", "SufficientPass123", null, null);

        mockMvc.perform(get("/api/v1/me/plan")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.limits.activeHabits").value(1))
                .andExpect(jsonPath("$.limits.dailyLogsPerHabit").value(1))
                .andExpect(jsonPath("$.usage.activeHabits").value(0))
                .andExpect(jsonPath("$.usage.dailyLogs").value(0));
    }

    @Test
    void accountPlanCanBeReadUnderTheWriteLockRequiredByLimitChecking() {
        authService.register("lock@example.com", "SufficientPass123", null, null);
        UUID accountId = accountRepository.findByEmail("lock@example.com").orElseThrow().getId();

        var plan = new TransactionTemplate(transactionManager)
                .execute(status -> planLimitService.lockPlanForLimitCheck(accountId));

        org.assertj.core.api.Assertions.assertThat(plan.name()).isEqualTo("FREE");
    }
}
