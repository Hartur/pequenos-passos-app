package app.pequenos.passos.api;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.plan.PlanLimitService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class PlanIntegrationTests {
    private static final String ZONE = "America/Fortaleza";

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
                .andExpect(jsonPath("$.usage.dailyLogs").value(0))
                .andExpect(jsonPath("$.usage.dailyLogsByHabit.length()").value(0));
    }

    @Test
    void premiumUsageReportsTodayLogsPerHabitNextToTheTotalAcrossHabits() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        var session = authService.register(email, "SufficientPass123", null, ZONE);
        var account = accountRepository.findByEmail(email).orElseThrow();
        account.changePlan(AccountPlan.PREMIUM);
        accountRepository.saveAndFlush(account);
        String token = session.accessToken();
        LocalDate today = LocalDate.now(ZoneId.of(ZONE));

        UUID reading = createHabit(token, "Leitura");
        UUID walking = createHabit(token, "Caminhada");
        UUID water = createHabit(token, "Água");
        UUID notLoggedToday = createHabit(token, "Meditação");
        createLogs(token, reading, today, 3);
        createLogs(token, walking, today, 2);
        createLogs(token, water, today, 1);
        createLogs(token, reading, today.minusDays(1), 2);
        createLogs(token, notLoggedToday, today.minusDays(1), 1);

        mockMvc.perform(get("/api/v1/me/plan").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PREMIUM"))
                .andExpect(jsonPath("$.limits.dailyLogsPerHabit").value(5))
                .andExpect(jsonPath("$.usage.activeHabits").value(4))
                .andExpect(jsonPath("$.usage.dailyLogs").value(6))
                .andExpect(jsonPath("$.usage.dailyLogsByHabit.length()").value(3))
                .andExpect(jsonPath("$.usage.dailyLogsByHabit[*].habitId").value(containsInAnyOrder(
                        reading.toString(), walking.toString(), water.toString())))
                .andExpect(jsonPath("$.usage.dailyLogsByHabit[?(@.habitId == '" + reading + "')].count").value(3))
                .andExpect(jsonPath("$.usage.dailyLogsByHabit[?(@.habitId == '" + walking + "')].count").value(2))
                .andExpect(jsonPath("$.usage.dailyLogsByHabit[?(@.habitId == '" + water + "')].count").value(1));
    }

    @Test
    void accountPlanCanBeReadUnderTheWriteLockRequiredByLimitChecking() {
        authService.register("lock@example.com", "SufficientPass123", null, null);
        UUID accountId = accountRepository.findByEmail("lock@example.com").orElseThrow().getId();

        var plan = new TransactionTemplate(transactionManager)
                .execute(status -> planLimitService.lockPlanForLimitCheck(accountId));

        org.assertj.core.api.Assertions.assertThat(plan.name()).isEqualTo("FREE");
    }

    private UUID createHabit(String token, String name) throws Exception {
        UUID habitId = UUID.randomUUID();
        mockMvc.perform(post("/api/v1/habits").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"" + habitId + "\",\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated());
        return habitId;
    }

    private void createLogs(String token, UUID habitId, LocalDate date, int count) throws Exception {
        for (int index = 0; index < count; index++) {
            mockMvc.perform(put("/api/v1/habits/" + habitId + "/logs/" + UUID.randomUUID())
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"date\":\"" + date + "\",\"timezone\":\"" + ZONE
                                    + "\",\"status\":\"DONE\",\"source\":\"WEB\"}"))
                    .andExpect(status().isCreated());
        }
    }
}
