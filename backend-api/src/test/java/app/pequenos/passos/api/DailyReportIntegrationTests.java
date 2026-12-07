package app.pequenos.passos.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.habit.HabitService;
import app.pequenos.passos.api.habitlog.HabitLogService;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class DailyReportIntegrationTests {
    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;
    @Autowired HabitService habitService;
    @Autowired HabitLogService habitLogService;
    @Autowired MockMvc mockMvc;

    @Test
    void reportIncludesNoRecordAndDoesNotConfuseItWithNotDone() throws Exception {
        String accountEmail = email();
        var session = authService.register(accountEmail, "SufficientPass123", null, "America/Fortaleza");
        var account = accountRepository.findByEmail(accountEmail).orElseThrow();
        LocalDate today = LocalDate.now(java.time.ZoneId.of(account.getTimezone()));
        LocalDate unrecordedDate = today.minusDays(1);
        LocalDate recordedDate = today;
        var habit = createHabit(account.getId(), "Leitura");
        createLog(account.getId(), habit.getId(), recordedDate, HabitLogStatus.NOT_DONE);

        mockMvc.perform(get("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken())
                        .param("from", unrecordedDate.toString())
                        .param("to", recordedDate.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habits.length()").value(1))
                .andExpect(jsonPath("$.habits[0].id").value(habit.getId().toString()))
                .andExpect(jsonPath("$.habits[0].days[0].date").value(unrecordedDate.toString()))
                .andExpect(jsonPath("$.habits[0].days[0].statuses[0]").value("NO_RECORD"))
                .andExpect(jsonPath("$.habits[0].days[1].statuses[0]").value("NOT_DONE"));
    }

    @Test
    void premiumReportPreservesMultipleDailyStatusesInDeclarationOrder() throws Exception {
        String accountEmail = email();
        var session = authService.register(accountEmail, "SufficientPass123", null, "UTC");
        var account = accountRepository.findByEmail(accountEmail).orElseThrow();
        account.changePlan(AccountPlan.PREMIUM);
        accountRepository.saveAndFlush(account);
        LocalDate date = LocalDate.now(java.time.ZoneId.of("UTC"));
        var habit = createHabit(account.getId(), "Caminhada");
        createLog(account.getId(), habit.getId(), date, HabitLogStatus.PARTIALLY_DONE);
        createLog(account.getId(), habit.getId(), date, HabitLogStatus.DONE);

        mockMvc.perform(get("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken())
                        .param("from", date.toString())
                        .param("to", date.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habits[0].days[0].statuses.length()").value(2))
                .andExpect(jsonPath("$.habits[0].days[0].statuses[0]").value("PARTIALLY_DONE"))
                .andExpect(jsonPath("$.habits[0].days[0].statuses[1]").value("DONE"));
    }

    @Test
    void reportIsScopedToTheAuthenticatedAccountAndRejectsInvalidRanges() throws Exception {
        String ownerEmail = email();
        var owner = authService.register(ownerEmail, "SufficientPass123", null, "UTC");
        String otherEmail = email();
        var other = authService.register(otherEmail, "SufficientPass123", null, "UTC");
        createHabit(accountRepository.findByEmail(ownerEmail).orElseThrow().getId(), "Estudo");
        LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);

        mockMvc.perform(get("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + other.accessToken())
                        .param("from", today.toString())
                        .param("to", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habits").isEmpty());

        mockMvc.perform(get("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
                        .param("from", today.toString())
                        .param("to", today.minusDays(1).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
    }

    @Test
    void reportRejectsRangesLongerThanOneYear() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, "UTC");
        LocalDate end = LocalDate.now(java.time.ZoneOffset.UTC);

        mockMvc.perform(get("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken())
                        .param("from", end.minusDays(366).toString())
                        .param("to", end.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_PERIOD_TOO_LARGE"));
    }

    @Test
    void reportIsBlockedUntilTheActiveHabitChoiceIsResolved() throws Exception {
        String accountEmail = email();
        var session = authService.register(accountEmail, "SufficientPass123", null, "UTC");
        var account = accountRepository.findByEmail(accountEmail).orElseThrow();
        account.setActiveHabitChoicePending(true);
        accountRepository.saveAndFlush(account);
        LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);

        mockMvc.perform(get("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken())
                        .param("from", today.toString())
                        .param("to", today.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_HABIT_CHOICE_REQUIRED"));
    }

    private app.pequenos.passos.api.habit.Habit createHabit(UUID accountId, String name) {
        return habitService.create(accountId, new HabitService.HabitData(UUID.randomUUID(), name, null, null, null,
                null, null, null, null, null, LocalDate.now(java.time.ZoneOffset.UTC)));
    }

    private void createLog(UUID accountId, UUID habitId, LocalDate date, HabitLogStatus status) {
        habitLogService.upsert(accountId, habitId, UUID.randomUUID(), new HabitLogService.LogData(date, "UTC", status,
                null, null, null, HabitLogSource.WEB, null));
    }

    private String email() { return UUID.randomUUID() + "@example.com"; }

}
