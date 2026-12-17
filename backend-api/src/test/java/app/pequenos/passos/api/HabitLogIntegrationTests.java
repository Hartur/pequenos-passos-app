package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.habitlog.HabitLogRepository;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import tools.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class HabitLogIntegrationTests {
    private static final String ZONE = "America/Fortaleza";

    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;
    @Autowired HabitLogRepository logRepository;
    @Autowired ObjectMapper objectMapper;
    @Autowired MockMvc mockMvc;

    @Test
    void putIsIdempotentCorrectionDoesNotConsumeAnotherSlotAndDeleteReleasesSlot() throws Exception {
        String email = email();
        var session = authService.register(email, "SufficientPass123", null, ZONE);
        UUID accountId = accountRepository.findByEmail(email).orElseThrow().getId();
        UUID habitId = createHabit(session.accessToken(), "Leitura");
        UUID firstLogId = UUID.randomUUID();
        LocalDate date = LocalDate.now(ZoneId.of(ZONE));

        mockMvc.perform(put(logPath(habitId, firstLogId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(firstLogId.toString()));

        mockMvc.perform(put(logPath(habitId, firstLogId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "PARTIALLY_DONE", "WEB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_DONE"));

        assertThat(logRepository.countByAccountIdAndHabitIdAndRecordDate(accountId, habitId, date)).isEqualTo(1);

        mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLAN_LIMIT_DAILY_LOGS"))
                .andExpect(jsonPath("$.limit").value(1));

        mockMvc.perform(get(logCollectionPath(habitId)).param("from", date.toString()).param("to", date.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(get("/api/v1/me/plan")
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usage.dailyLogs").value(1));

        mockMvc.perform(delete(logPath(habitId, firstLogId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isNoContent());

        mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "NOT_DONE", "WEB")))
                .andExpect(status().isCreated());
    }

    @Test
    void logReadsAndWritesAreScopedToAccountAndHabit() throws Exception {
        String ownerEmail = email();
        var owner = authService.register(ownerEmail, "SufficientPass123", null, ZONE);
        var other = authService.register(email(), "SufficientPass123", null, ZONE);
        UUID habitId = createHabit(owner.accessToken(), "Leitura");
        UUID logId = UUID.randomUUID();
        LocalDate date = LocalDate.now(ZoneId.of(ZONE));
        mockMvc.perform(put(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(owner.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isCreated());

        mockMvc.perform(get(logCollectionPath(habitId)).param("from", date.toString()).param("to", date.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(other.accessToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HABIT_NOT_FOUND"));

        mockMvc.perform(put(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(other.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "NOT_DONE", "WEB")))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(other.accessToken())))
                .andExpect(status().isNotFound());

        assertThat(logRepository.countByAccountIdAndHabitIdAndRecordDate(
                accountRepository.findByEmail(ownerEmail).orElseThrow().getId(), habitId, date))
                .isEqualTo(1);
    }

    @Test
    void existingLogUuidCannotBeMovedToAnotherHabit() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, ZONE);
        UUID firstHabit = createHabit(session.accessToken(), "Primeiro");
        UUID logId = UUID.randomUUID();
        LocalDate date = LocalDate.now(ZoneId.of(ZONE));
        mockMvc.perform(put(logPath(firstHabit, logId)).header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/habits/{habitId}/archive", firstHabit)
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isOk());
        UUID secondHabit = createHabit(session.accessToken(), "Segundo");

        mockMvc.perform(put(logPath(secondHabit, logId)).header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "NOT_DONE", "WEB")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HABIT_LOG_ID_ALREADY_EXISTS"));
    }

    @Test
    void archivedHabitRejectsNewLogsButAllowsCorrectionAndDeletionOfExistingLogs() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, ZONE);
        UUID habitId = createHabit(session.accessToken(), "Leitura");
        UUID logId = UUID.randomUUID();
        LocalDate date = LocalDate.now(ZoneId.of(ZONE));
        mockMvc.perform(put(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/habits/{habitId}/archive", habitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isOk());

        mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HABIT_ARCHIVED"));

        mockMvc.perform(put(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "PARTIALLY_DONE", "WEB")))
                .andExpect(status().isOk());

        mockMvc.perform(delete(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isNoContent());
    }

    @Test
    void pendingActiveHabitChoiceBlocksLogReadsAndWrites() throws Exception {
        String email = email();
        var session = authService.register(email, "SufficientPass123", null, ZONE);
        UUID habitId = createHabit(session.accessToken(), "Leitura");
        UUID logId = UUID.randomUUID();
        LocalDate date = LocalDate.now(ZoneId.of(ZONE));
        mockMvc.perform(put(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isCreated());
        var account = accountRepository.findByEmail(email).orElseThrow();
        account.setActiveHabitChoicePending(true);
        accountRepository.saveAndFlush(account);

        mockMvc.perform(get(logCollectionPath(habitId)).param("from", date.toString()).param("to", date.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_HABIT_CHOICE_REQUIRED"));
        mockMvc.perform(put(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "PARTIALLY_DONE", "WEB")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_HABIT_CHOICE_REQUIRED"));
        mockMvc.perform(delete(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_HABIT_CHOICE_REQUIRED"));
    }

    @Test
    void dateValidationAllowsTomorrowButRejectsAnythingFurtherAndInvalidTimezones() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, ZONE);
        UUID habitId = createHabit(session.accessToken(), "Leitura");
        LocalDate tomorrow = LocalDate.now(ZoneId.of(ZONE)).plusDays(1);

        mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(logRequest(tomorrow, "DONE", "WEB")))
                .andExpect(status().isCreated());

        mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(logRequest(tomorrow.plusDays(1), "DONE", "WEB")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LOG_DATE_TOO_FAR_IN_FUTURE"));

        mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + tomorrow + "\",\"timezone\":\"invalid/zone\",\"status\":\"DONE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TIMEZONE"));
    }

    @Test
    void simultaneousLogsCannotExceedFreeDailyLimit() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, ZONE);
        UUID habitId = createHabit(session.accessToken(), "Leitura");
        LocalDate date = LocalDate.now(ZoneId.of(ZONE));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = executor.submit(() -> createLogStatus(session.accessToken(), habitId, UUID.randomUUID(), date));
            Future<Integer> second = executor.submit(() -> createLogStatus(session.accessToken(), habitId, UUID.randomUUID(), date));
            assertThat(java.util.List.of(first.get(), second.get())).containsExactlyInAnyOrder(201, 409);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void premiumPlanAllowsFiveLogsPerHabitAndDate() throws Exception {
        String email = email();
        var session = authService.register(email, "SufficientPass123", null, ZONE);
        var account = accountRepository.findByEmail(email).orElseThrow();
        account.changePlan(AccountPlan.PREMIUM);
        accountRepository.saveAndFlush(account);
        UUID habitId = createHabit(session.accessToken(), "Leitura");
        LocalDate date = LocalDate.now(ZoneId.of(ZONE));

        for (int index = 0; index < 5; index++) {
            mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                            .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                            .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLAN_LIMIT_DAILY_LOGS"))
                .andExpect(jsonPath("$.limit").value(5));
    }

    @Test
    void correctingAnEarlierLogKeepsItsDeclarationTimeAndDoesNotReorderThePremiumDay() throws Exception {
        String email = email();
        var session = authService.register(email, "SufficientPass123", null, ZONE);
        var account = accountRepository.findByEmail(email).orElseThrow();
        account.changePlan(AccountPlan.PREMIUM);
        accountRepository.saveAndFlush(account);
        UUID habitId = createHabit(session.accessToken(), "Leitura");
        LocalDate date = LocalDate.now(ZoneId.of(ZONE));
        UUID morningLogId = UUID.randomUUID();

        String created = mockMvc.perform(put(logPath(habitId, morningLogId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(put(logPath(habitId, UUID.randomUUID()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "NOT_DONE", "WEB")))
                .andExpect(status().isCreated());

        String corrected = mockMvc.perform(put(logPath(habitId, morningLogId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "PARTIALLY_DONE", "WEB")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        var createdJson = objectMapper.readTree(created);
        var correctedJson = objectMapper.readTree(corrected);
        assertThat(correctedJson.get("declaredAt")).isEqualTo(createdJson.get("declaredAt"));
        assertThat(correctedJson.get("createdAt")).isEqualTo(createdJson.get("createdAt"));
        assertThat(java.time.Instant.parse(correctedJson.get("updatedAt").asString()))
                .isAfter(java.time.Instant.parse(createdJson.get("updatedAt").asString()));

        mockMvc.perform(get("/api/v1/reports/daily").param("from", date.toString()).param("to", date.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habits[0].days[0].statuses.length()").value(2))
                .andExpect(jsonPath("$.habits[0].days[0].statuses[0]").value("PARTIALLY_DONE"))
                .andExpect(jsonPath("$.habits[0].days[0].statuses[1]").value("NOT_DONE"));

        mockMvc.perform(get(logCollectionPath(habitId)).param("from", date.toString()).param("to", date.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(morningLogId.toString()))
                .andExpect(jsonPath("$[0].status").value("PARTIALLY_DONE"))
                .andExpect(jsonPath("$[1].status").value("NOT_DONE"));
    }

    private UUID createHabit(String accessToken, String name) throws Exception {
        UUID habitId = UUID.randomUUID();
        String body = objectMapper.writeValueAsString(new HabitPayload(habitId, name));
        mockMvc.perform(post("/api/v1/habits").header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        return habitId;
    }

    private int createLogStatus(String accessToken, UUID habitId, UUID logId, LocalDate date) throws Exception {
        return mockMvc.perform(put(logPath(habitId, logId)).header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON).content(logRequest(date, "DONE", "WEB")))
                .andReturn().getResponse().getStatus();
    }

    private String logRequest(LocalDate date, String status, String source) {
        return "{\"date\":\"" + date + "\",\"timezone\":\"" + ZONE + "\",\"status\":\"" + status
                + "\",\"source\":\"" + source + "\",\"quantity\":1.5,\"durationMinutes\":15,\"observation\":\"feito\"}";
    }

    private String logPath(UUID habitId, UUID logId) { return "/api/v1/habits/" + habitId + "/logs/" + logId; }
    private String logCollectionPath(UUID habitId) { return "/api/v1/habits/" + habitId + "/logs"; }
    private String email() { return UUID.randomUUID() + "@example.com"; }
    private String bearer(String token) { return "Bearer " + token; }

    public record HabitPayload(UUID id, String name) { }
}
