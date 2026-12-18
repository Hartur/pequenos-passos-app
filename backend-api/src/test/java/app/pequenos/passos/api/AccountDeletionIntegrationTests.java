package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.auth.EmailConfirmationService;
import app.pequenos.passos.api.auth.PasswordResetService;
import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import app.pequenos.passos.api.habit.HabitService;
import app.pequenos.passos.api.habitlog.HabitLogService;
import app.pequenos.passos.api.subscription.SubscriptionService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Account deletion is a permanent removal: it must remove every row of the account and nothing else. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "management.health.mail.enabled=false"
})
class AccountDeletionIntegrationTests {
    /** Every table holding account data, keyed by the column that points to the account. */
    private static final Map<String, String> ACCOUNT_TABLES = new LinkedHashMap<>();

    static {
        ACCOUNT_TABLES.put("app.user_account", "id");
        ACCOUNT_TABLES.put("app.refresh_token", "account_id");
        ACCOUNT_TABLES.put("app.habit", "account_id");
        ACCOUNT_TABLES.put("app.habit_log", "account_id");
        ACCOUNT_TABLES.put("app.habit_goal_history", "account_id");
        ACCOUNT_TABLES.put("app.sync_tombstone", "account_id");
        ACCOUNT_TABLES.put("app.subscription", "account_id");
        ACCOUNT_TABLES.put("app.data_export_request", "account_id");
        ACCOUNT_TABLES.put("app.password_reset_token", "account_id");
        ACCOUNT_TABLES.put("app.email_confirmation_token", "account_id");
    }

    private static final String PASSWORD = "SufficientPass123";

    @Autowired MockMvc mockMvc;
    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;
    @Autowired HabitService habitService;
    @Autowired HabitLogService logService;
    @Autowired SubscriptionService subscriptionService;
    @Autowired PasswordResetService passwordResetService;
    @Autowired EmailConfirmationService emailConfirmationService;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockitoBean JavaMailSender mailSender;

    @Test
    void accountDeletionRemovesEveryRowOfTheAccountAndKeepsEveryRowOfOtherAccounts() throws Exception {
        // A new table with account data must be added to ACCOUNT_TABLES, so this test keeps covering it.
        assertThat(jdbcTemplate.queryForList("select 'app.' || table_name from information_schema.columns "
                + "where table_schema = 'app' and column_name = 'account_id'", String.class))
                .containsExactlyInAnyOrderElementsOf(ACCOUNT_TABLES.keySet().stream()
                        .filter(table -> !table.equals("app.user_account")).toList());

        String accessTokenA = populateAccount("deleted-account@example.com");
        UUID accountA = accountId("deleted-account@example.com");
        populateAccount("kept-account@example.com");
        UUID accountB = accountId("kept-account@example.com");

        Map<String, Integer> countsA = countsFor(accountA);
        Map<String, Integer> countsB = countsFor(accountB);
        Map<String, Integer> totals = totalCounts();
        // The fixture must reach every table, or the assertions below would prove nothing for that table.
        assertThat(countsA).allSatisfy((table, count) -> assertThat(count).as(table).isPositive());
        assertThat(countsB).allSatisfy((table, count) -> assertThat(count).as(table).isPositive());
        assertThat(countsB).isEqualTo(countsA);

        mockMvc.perform(delete("/api/v1/me")
                        .header("Authorization", "Bearer " + accessTokenA)
                        .contentType("application/json")
                        .content("{\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isNoContent());

        assertThat(countsFor(accountA)).allSatisfy((table, count) -> assertThat(count).as(table).isZero());
        assertThat(countsFor(accountB)).isEqualTo(countsB);
        Map<String, Integer> expectedTotals = new LinkedHashMap<>();
        totals.forEach((table, total) -> expectedTotals.put(table, total - countsA.get(table)));
        assertThat(totalCounts()).isEqualTo(expectedTotals);
    }

    /** Creates an account with rows in every account table and returns its access token. */
    private String populateAccount(String email) {
        String accessToken = authService.register(email, PASSWORD, null, "UTC").accessToken();
        authService.login(email, PASSWORD);
        UUID accountId = accountId(email);

        subscriptionService.subscribe(accountId);

        LocalDate today = LocalDate.now();
        UUID goalHabit = UUID.randomUUID();
        habitService.create(accountId, habitData(goalHabit, "Leitura", new BigDecimal("10"), today.minusDays(10)));
        habitService.update(accountId, goalHabit, habitData(goalHabit, "Leitura", new BigDecimal("15"),
                today.minusDays(10)));
        UUID plainHabit = UUID.randomUUID();
        habitService.create(accountId, habitData(plainHabit, "Caminhada", null, today.minusDays(10)));
        addLog(accountId, goalHabit, today);
        addLog(accountId, goalHabit, today.minusDays(1));
        addLog(accountId, plainHabit, today);
        UUID removedHabit = UUID.randomUUID();
        habitService.create(accountId, habitData(removedHabit, "Removido", null, today));
        habitService.delete(accountId, removedHabit);

        insertDataExport(accountId, "READY", new byte[] { 1, 2, 3 });
        insertDataExport(accountId, "FAILED", null);

        passwordResetService.request(email);
        emailConfirmationService.sendConfirmation(accountRepository.findById(accountId).orElseThrow());
        return accessToken;
    }

    private HabitService.HabitData habitData(UUID habitId, String name, BigDecimal goal, LocalDate startDate) {
        return new HabitService.HabitData(habitId, name, null, null, goal == null ? null : "páginas", goal, null,
                List.of(), null, null, startDate);
    }

    private void addLog(UUID accountId, UUID habitId, LocalDate date) {
        logService.upsert(accountId, habitId, UUID.randomUUID(), new HabitLogService.LogData(date, "UTC",
                HabitLogStatus.DONE, null, null, null, HabitLogSource.WEB, null));
    }

    private void insertDataExport(UUID accountId, String status, byte[] fileBytes) {
        Instant now = Instant.now();
        jdbcTemplate.update("insert into app.data_export_request (id, account_id, status, created_at, expires_at, file_bytes) "
                        + "values (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), accountId, status, Timestamp.from(now), Timestamp.from(now.plus(Duration.ofDays(7))),
                fileBytes);
    }

    private UUID accountId(String email) {
        return accountRepository.findByEmail(email).orElseThrow().getId();
    }

    private Map<String, Integer> countsFor(UUID accountId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        ACCOUNT_TABLES.forEach((table, column) -> counts.put(table, jdbcTemplate.queryForObject(
                "select count(*) from " + table + " where " + column + " = ?", Integer.class, accountId)));
        return counts;
    }

    private Map<String, Integer> totalCounts() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        ACCOUNT_TABLES.keySet().forEach(table -> counts.put(table,
                jdbcTemplate.queryForObject("select count(*) from " + table, Integer.class)));
        return counts;
    }
}
