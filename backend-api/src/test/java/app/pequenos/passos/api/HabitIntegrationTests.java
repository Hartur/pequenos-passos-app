package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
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
class HabitIntegrationTests {
    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;
    @Autowired ObjectMapper objectMapper;
    @Autowired MockMvc mockMvc;

    @Test
    void habitReadsAndWritesAreScopedToAuthenticatedAccount() throws Exception {
        var owner = authService.register(email(), "SufficientPass123", null, null);
        var other = authService.register(email(), "SufficientPass123", null, null);
        UUID habitId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createHabit(habitId, "Leitura")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(habitId.toString()))
                .andExpect(jsonPath("$.name").value("Leitura"))
                .andExpect(jsonPath("$.daysOfWeek").isArray());

        mockMvc.perform(get("/api/v1/habits/{habitId}", habitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(other.accessToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HABIT_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(other.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(put("/api/v1/habits/{habitId}", habitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(other.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createHabit(habitId, "Outro nome")))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/habits/{habitId}", habitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(other.accessToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void freePlanLimitCanBeReusedAfterArchivingButRejectsUnarchiveOverCapacity() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, null);
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(createHabit(firstId, "Primeiro")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(createHabit(secondId, "Segundo")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLAN_LIMIT_ACTIVE_HABITS"))
                .andExpect(jsonPath("$.limit").value(1));

        mockMvc.perform(post("/api/v1/habits/{habitId}/archive", firstId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archivedAt").isNotEmpty());

        mockMvc.perform(post("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(createHabit(secondId, "Segundo")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/habits/{habitId}/unarchive", firstId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLAN_LIMIT_ACTIVE_HABITS"));
    }

    @Test
    void concurrentHabitCreationCannotExceedFreePlanLimit() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, null);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = executor.submit(() -> createHabitStatus(session.accessToken(), UUID.randomUUID(), "Primeiro"));
            Future<Integer> second = executor.submit(() -> createHabitStatus(session.accessToken(), UUID.randomUUID(), "Segundo"));

            var statuses = java.util.List.of(first.get(), second.get());
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void pendingActiveHabitChoiceBlocksHabitReadsAndMutations() throws Exception {
        String accountEmail = email();
        var session = authService.register(accountEmail, "SufficientPass123", null, null);
        var account = accountRepository.findByEmail(accountEmail).orElseThrow();
        account.setActiveHabitChoicePending(true);
        accountRepository.saveAndFlush(account);

        mockMvc.perform(get("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_HABIT_CHOICE_REQUIRED"));

        mockMvc.perform(post("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createHabit(UUID.randomUUID(), "Leitura")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_HABIT_CHOICE_REQUIRED"));
    }

    @Test
    void invalidSelectedDaysAreRejected() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, null);
        var request = new HabitServicePayload(UUID.randomUUID(), "Leitura", "SELECTED_DAYS", java.util.List.of(1, 8));

        mockMvc.perform(post("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_HABIT_SCHEDULE"));
    }

    private String email() { return UUID.randomUUID() + "@example.com"; }
    private String bearer(String accessToken) { return "Bearer " + accessToken; }

    private int createHabitStatus(String accessToken, UUID habitId, String name) throws Exception {
        return mockMvc.perform(post("/api/v1/habits")
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON).content(createHabit(habitId, name)))
                .andReturn().getResponse().getStatus();
    }

    private String createHabit(UUID id, String name) {
        try {
            return objectMapper.writeValueAsString(new HabitPayload(id, name));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    public record HabitPayload(UUID id, String name) { }
    public record HabitServicePayload(UUID id, String name, String frequency, java.util.List<Integer> daysOfWeek) { }
}
