package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.habit.HabitService;
import app.pequenos.passos.api.habitlog.HabitLogRepository;
import app.pequenos.passos.api.habitlog.HabitLogService;
import app.pequenos.passos.api.subscription.SubscriptionRepository;
import app.pequenos.passos.api.subscription.SubscriptionService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "subscription.period=30d"
})
class SyncVersioningIntegrationTests {
    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;
    @Autowired HabitRepository habitRepository;
    @Autowired HabitLogRepository logRepository;
    @Autowired HabitService habitService;
    @Autowired HabitLogService logService;
    @Autowired SubscriptionService subscriptionService;
    @Autowired SubscriptionRepository subscriptionRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mockMvc;

    @Test
    void everyHabitWritePathAdvancesTheAccountCounterAndMarksTheRow() {
        UUID accountId = createAccount();
        UUID habitId = UUID.randomUUID();

        habitService.create(accountId, habitData(habitId, "Leitura"));
        assertThat(accountSeq(accountId)).isEqualTo(1);
        assertThat(habitSeqAndVersion(habitId)).containsExactly(1L, 1L);

        habitService.update(accountId, habitId, habitData(habitId, "Leitura 2"));
        assertThat(accountSeq(accountId)).isEqualTo(2);
        assertThat(habitSeqAndVersion(habitId)).containsExactly(2L, 2L);

        habitService.archive(accountId, habitId);
        assertThat(habitSeqAndVersion(habitId)).containsExactly(3L, 3L);

        habitService.unarchive(accountId, habitId);
        assertThat(habitSeqAndVersion(habitId)).containsExactly(4L, 4L);

        // Archiving an already archived habit changes nothing and must not consume a number.
        habitService.archive(accountId, habitId);
        habitService.archive(accountId, habitId);
        assertThat(accountSeq(accountId)).isEqualTo(5);

        habitService.delete(accountId, habitId);
        assertThat(accountSeq(accountId)).isEqualTo(6);
        assertThat(tombstone(accountId, "HABIT", habitId)).containsEntry("reason", "DELETED")
                .containsEntry("version", 6L).containsEntry("change_seq", 6L);
    }

    @Test
    void logWritePathsAdvanceTheCounterAndDeleteWritesTombstone() {
        UUID accountId = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(accountId, habitData(habitId, "Leitura"));
        UUID logId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        logService.upsert(accountId, habitId, logId, logData(today, HabitLogSource.NOTIFICATION, null, null));
        var created = logRepository.findById(logId).orElseThrow();
        assertThat(created.getVersion()).isEqualTo(1);
        assertThat(created.getChangeSeq()).isEqualTo(2);

        logService.upsert(accountId, habitId, logId, logData(today, HabitLogSource.WEB, null, null));
        var corrected = logRepository.findById(logId).orElseThrow();
        assertThat(corrected.getVersion()).isEqualTo(2);
        assertThat(corrected.getChangeSeq()).isEqualTo(3);
        assertThat(corrected.getSource()).isEqualTo(HabitLogSource.NOTIFICATION);
        assertThat(corrected.getDeclaredAt()).isEqualTo(created.getDeclaredAt());

        logService.delete(accountId, habitId, logId);
        assertThat(accountSeq(accountId)).isEqualTo(4);
        assertThat(tombstone(accountId, "HABIT_LOG", logId)).containsEntry("reason", "DELETED")
                .containsEntry("version", 3L).containsEntry("change_seq", 4L);
    }

    @Test
    void recreatingAnEntityWithAMarkedIdentifierClearsTheMarker() {
        UUID accountId = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(accountId, habitData(habitId, "Leitura"));
        UUID logId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        logService.upsert(accountId, habitId, logId, logData(today, HabitLogSource.ANDROID, null, null));
        logService.delete(accountId, habitId, logId);
        assertThat(tombstoneCount(accountId, "HABIT_LOG", logId)).isEqualTo(1);

        logService.upsert(accountId, habitId, logId, logData(today, HabitLogSource.ANDROID, null, null));
        assertThat(tombstoneCount(accountId, "HABIT_LOG", logId)).isZero();

        habitService.delete(accountId, habitId);
        assertThat(tombstoneCount(accountId, "HABIT", habitId)).isEqualTo(1);
        habitService.create(accountId, habitData(habitId, "Leitura de volta"));
        assertThat(tombstoneCount(accountId, "HABIT", habitId)).isZero();
    }

    @Test
    void staleVersionIsRejectedWithTheCurrentVersionAndMissingVersionIsNotChecked() {
        UUID accountId = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(accountId, habitData(habitId, "Leitura"));
        habitService.update(accountId, habitId, habitData(habitId, "Leitura 2"));

        assertThatThrownBy(() -> habitService.update(accountId, habitId, withVersion(habitData(habitId, "X"), 1L)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("VERSION_CONFLICT");
                    assertThat(e.getProperties()).containsEntry("currentVersion", 2L);
                });
        habitService.update(accountId, habitId, withVersion(habitData(habitId, "Y"), 2L));
        habitService.update(accountId, habitId, habitData(habitId, "Z"));
        assertThat(habitRepository.findById(habitId).orElseThrow().getVersion()).isEqualTo(4);
    }

    @Test
    void logStaleVersionIsRejectedOverHttpAndNotificationSourceIsAccepted() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        var session = authService.register(email, "SufficientPass123", null, "UTC");
        UUID accountId = accountRepository.findByEmail(email).orElseThrow().getId();
        UUID habitId = UUID.randomUUID();
        upgrade(accountId);
        habitService.create(accountId, habitData(habitId, "Leitura"));
        UUID logId = UUID.randomUUID();
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        String path = "/api/v1/habits/" + habitId + "/logs/" + logId;
        String auth = "Bearer " + session.accessToken();

        mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + today + "\",\"status\":\"DONE\",\"source\":\"NOTIFICATION\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("NOTIFICATION"))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + today + "\",\"status\":\"PARTIALLY_DONE\",\"source\":\"WEB\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("NOTIFICATION"))
                .andExpect(jsonPath("$.version").value(2));

        mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + today + "\",\"status\":\"DONE\",\"version\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
                .andExpect(jsonPath("$.currentVersion").value(2));

        mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + today + "\",\"status\":\"DONE\",\"version\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3));

        mockMvc.perform(post("/api/v1/habits").header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Outro\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void declaredAtComesFromTheClientButNeverFromTheFuture() {
        UUID accountId = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(accountId, habitData(habitId, "Leitura"));
        Instant earlier = Instant.now().minusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        upgrade(accountId);

        logService.upsert(accountId, habitId, first, logData(today, HabitLogSource.ANDROID, earlier, null));
        logService.upsert(accountId, habitId, second,
                logData(today, HabitLogSource.ANDROID, Instant.now().plusSeconds(86400), null));

        assertThat(logRepository.findById(first).orElseThrow().getDeclaredAt()).isEqualTo(earlier);
        assertThat(logRepository.findById(second).orElseThrow().getDeclaredAt()).isBefore(Instant.now().plusSeconds(5));
    }

    @Test
    void archivedHabitAcceptsLogsDeclaredBeforeArchivingButNotAfter() {
        UUID accountId = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(accountId, habitData(habitId, "Leitura"));
        Instant beforeArchive = Instant.now().minusSeconds(60);
        habitService.archive(accountId, habitId);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        logService.upsert(accountId, habitId, UUID.randomUUID(),
                logData(today.minusDays(1), HabitLogSource.ANDROID, beforeArchive, null));

        assertThatThrownBy(() -> logService.upsert(accountId, habitId, UUID.randomUUID(),
                logData(today, HabitLogSource.WEB, null, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("HABIT_ARCHIVED"));
        assertThatThrownBy(() -> logService.upsert(accountId, habitId, UUID.randomUUID(),
                logData(today, HabitLogSource.ANDROID, Instant.now().plusSeconds(60), null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("HABIT_ARCHIVED"));
    }

    @Test
    void choosingTheActiveHabitHidesTheOthersWithTombstonesAndResubscribingResendsThem() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        UUID kept = UUID.randomUUID();
        UUID hidden = UUID.randomUUID();
        habitService.create(accountId, habitData(kept, "Mantido"));
        habitService.create(accountId, habitData(hidden, "Ocultado"));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        UUID hiddenLog1 = UUID.randomUUID();
        UUID hiddenLog2 = UUID.randomUUID();
        logService.upsert(accountId, hidden, hiddenLog1, logData(today, HabitLogSource.WEB, null, null));
        logService.upsert(accountId, hidden, hiddenLog2, logData(today.minusDays(1), HabitLogSource.WEB, null, null));
        subscriptionService.cancel(accountId);
        Instant expiredAt = subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt().plusSeconds(1);
        subscriptionService.processDueSubscriptions(expiredAt);
        long before = accountSeq(accountId);

        subscriptionService.chooseActiveHabit(accountId, kept);

        assertThat(accountSeq(accountId)).isEqualTo(before + 2);
        assertThat(tombstone(accountId, "HABIT", hidden)).containsEntry("reason", "HIDDEN");
        assertThat(tombstoneCount(accountId, "HABIT", kept)).isZero();
        assertThat(habitRepository.findById(hidden).orElseThrow().getChangeSeq())
                .isEqualTo(tombstone(accountId, "HABIT", hidden).get("change_seq"));
        long afterHide = accountSeq(accountId);
        long logSeqBefore = logRepository.findById(hiddenLog1).orElseThrow().getChangeSeq();

        subscriptionService.subscribe(accountId);

        assertThat(tombstoneCount(accountId, "HABIT", hidden)).isZero();
        assertThat(habitRepository.findById(hidden).orElseThrow().getChangeSeq()).isGreaterThan(afterHide);
        var log1 = logRepository.findById(hiddenLog1).orElseThrow();
        var log2 = logRepository.findById(hiddenLog2).orElseThrow();
        assertThat(log1.getChangeSeq()).isGreaterThan(afterHide).isGreaterThan(logSeqBefore);
        assertThat(log2.getChangeSeq()).isGreaterThan(afterHide).isNotEqualTo(log1.getChangeSeq());
        assertThat(log1.getVersion()).isEqualTo(2);
        assertThat(accountSeq(accountId)).isEqualTo(afterHide + 3);
    }

    @Test
    void expiringWithOnlyArchivedHabitsHidesThemWithTombstones() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        UUID archived = UUID.randomUUID();
        habitService.create(accountId, habitData(archived, "Arquivado"));
        habitService.archive(accountId, archived);
        subscriptionService.cancel(accountId);

        subscriptionService.processDueSubscriptions(
                subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt().plusSeconds(1));

        assertThat(tombstone(accountId, "HABIT", archived)).containsEntry("reason", "HIDDEN");
        assertThat(accountSeq(accountId)).isEqualTo(3);
    }

    @Test
    void concurrentWritesOnTheSameAccountGetDistinctNumbers() throws Exception {
        UUID accountId = createAccount();
        upgrade(accountId);
        int writers = 8;
        ExecutorService executor = Executors.newFixedThreadPool(writers);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < writers; i++) {
                String name = "Hábito " + i;
                futures.add(executor.submit(() -> habitService.create(accountId, habitData(UUID.randomUUID(), name))));
            }
            for (Future<?> future : futures) future.get();
        } finally {
            executor.shutdown();
        }

        List<Long> seqs = jdbc.queryForList("select change_seq from app.habit where account_id = ? order by change_seq",
                Long.class, accountId);
        assertThat(seqs).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L);
        assertThat(accountSeq(accountId)).isEqualTo(8);
    }

    private UUID createAccount() {
        String email = UUID.randomUUID() + "@example.com";
        authService.register(email, "SufficientPass123", null, "UTC");
        return accountRepository.findByEmail(email).orElseThrow().getId();
    }

    private void upgrade(UUID accountId) {
        jdbc.update("update app.user_account set plan = 'PREMIUM' where id = ?", accountId);
    }

    private long accountSeq(UUID accountId) {
        return jdbc.queryForObject("select change_seq from app.user_account where id = ?", Long.class, accountId);
    }

    private List<Long> habitSeqAndVersion(UUID habitId) {
        Map<String, Object> row = jdbc.queryForMap("select change_seq, version from app.habit where id = ?", habitId);
        return List.of((Long) row.get("change_seq"), (Long) row.get("version"));
    }

    private Map<String, Object> tombstone(UUID accountId, String type, UUID id) {
        return jdbc.queryForMap("select reason, version, change_seq from app.sync_tombstone "
                + "where account_id = ? and entity_type = ? and entity_id = ?", accountId, type, id);
    }

    private int tombstoneCount(UUID accountId, String type, UUID id) {
        return jdbc.queryForObject("select count(*) from app.sync_tombstone "
                + "where account_id = ? and entity_type = ? and entity_id = ?", Integer.class, accountId, type, id);
    }

    private HabitService.HabitData habitData(UUID id, String name) {
        return new HabitService.HabitData(id, name, null, null, null, null, null, List.of(), null, null,
                LocalDate.now(ZoneOffset.UTC));
    }

    private HabitService.HabitData withVersion(HabitService.HabitData data, Long version) {
        return new HabitService.HabitData(data.id(), data.name(), data.description(), data.category(), data.unit(),
                data.goal(), data.frequency(), data.daysOfWeek(), data.context(), data.preferredTime(),
                data.startDate(), version);
    }

    private HabitLogService.LogData logData(LocalDate date, HabitLogSource source, Instant declaredAt, Long version) {
        return new HabitLogService.LogData(date, "UTC", HabitLogStatus.DONE, null, null, null, source, null,
                declaredAt, version);
    }
}
