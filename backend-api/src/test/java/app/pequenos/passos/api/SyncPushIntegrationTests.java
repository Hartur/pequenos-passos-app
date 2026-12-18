package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import app.pequenos.passos.api.habit.HabitService;
import app.pequenos.passos.api.habitlog.HabitLogService;
import app.pequenos.passos.api.subscription.SubscriptionRepository;
import app.pequenos.passos.api.subscription.SubscriptionService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "subscription.period=30d"
})
class SyncPushIntegrationTests extends SyncTestSupport {
    @Autowired SubscriptionService subscriptionService;
    @Autowired SubscriptionRepository subscriptionRepository;

    @Test
    void appliesABatchAndIdenticalRetriesDoNotDuplicateAnything() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        String batch = batch(habit(habitId, "Leitura", null, null), log(logId, habitId, today(), "DONE", null, null));

        String first = postChangesBody(account, batch);
        assertThat(outcomes(first)).containsExactly("APPLIED", "APPLIED");
        assertThat(this.<Integer>read(first, "$.results[0].version")).isEqualTo(1);
        assertThat(this.<Integer>read(first, "$.results[0].changeSeq")).isEqualTo(1);
        assertThat(this.<Integer>read(first, "$.results[1].changeSeq")).isEqualTo(2);
        assertThat(this.<String>read(first, "$.results[1].type")).isEqualTo("HABIT_LOG");

        String retry = postChangesBody(account, batch);
        assertThat(outcomes(retry)).containsExactly("APPLIED", "APPLIED");
        assertThat(this.<Integer>read(retry, "$.results[0].version")).isEqualTo(1);
        assertThat(this.<Integer>read(retry, "$.results[1].version")).isEqualTo(1);
        assertThat(count("habit", account)).isEqualTo(1);
        assertThat(count("habit_log", account)).isEqualTo(1);
        assertThat(accountSeq(account)).isEqualTo(2);
    }

    @Test
    void updatesWithTheCurrentVersionAndTreatsStaleVersionsAsConflictOrIdempotent() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        postChangesBody(account, batch(habit(habitId, "Leitura", null, null)));

        String applied = postChangesBody(account, batch(habit(habitId, "Leitura 2", 1L, null)));
        assertThat(outcomes(applied)).containsExactly("APPLIED");
        assertThat(this.<Integer>read(applied, "$.results[0].version")).isEqualTo(2);

        // A device still on version 1 sending different content: conflict, with the current state.
        String conflict = postChangesBody(account, batch(habit(habitId, "Outro nome", 1L, null)));
        assertThat(outcomes(conflict)).containsExactly("CONFLICT");
        assertThat(this.<String>read(conflict, "$.results[0].code")).isEqualTo("VERSION_CONFLICT");
        assertThat(this.<String>read(conflict, "$.results[0].current.habit.name")).isEqualTo("Leitura 2");
        assertThat(this.<Integer>read(conflict, "$.results[0].current.version")).isEqualTo(2);

        // Creation without a base over an existing id with other content: conflict too.
        String createConflict = postChangesBody(account, batch(habit(habitId, "Diferente", null, null)));
        assertThat(outcomes(createConflict)).containsExactly("CONFLICT");

        // Stale version but the content is already the current one: success, nothing changes.
        String idempotent = postChangesBody(account, batch(habit(habitId, "Leitura 2", 1L, null)));
        assertThat(outcomes(idempotent)).containsExactly("APPLIED");
        assertThat(this.<Integer>read(idempotent, "$.results[0].version")).isEqualTo(2);
        assertThat(accountSeq(account)).isEqualTo(2);
    }

    @Test
    void logConflictsAndCorrectionsKeepOriginAndDeclaration() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        Instant declared = Instant.now().minusSeconds(3600);
        postChangesBody(account, batch(habit(habitId, "Leitura", null, null),
                log(logId, habitId, today(), "DONE", null, declared.toString(), "NOTIFICATION")));

        String corrected = postChangesBody(account, batch(
                log(logId, habitId, today(), "PARTIALLY_DONE", 1L, null, "WEB")));
        assertThat(outcomes(corrected)).containsExactly("APPLIED");
        var row = jdbc.queryForMap("select source, version, declared_at from app.habit_log where id = ?", logId);
        assertThat(row.get("source")).isEqualTo("NOTIFICATION");
        assertThat(row.get("version")).isEqualTo(2L);

        String stale = postChangesBody(account, batch(log(logId, habitId, today(), "NOT_DONE", 1L, null)));
        assertThat(outcomes(stale)).containsExactly("CONFLICT");
        assertThat(this.<String>read(stale, "$.results[0].current.log.status")).isEqualTo("PARTIALLY_DONE");
    }

    @Test
    void refusesWhatThePlanDoesNotAllowWithTheCodeAndLimit() throws Exception {
        Account account = createAccount();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID archived = UUID.randomUUID();
        UUID log1 = UUID.randomUUID();
        UUID log2 = UUID.randomUUID();

        String body = postChangesBody(account, batch(
                habit(first, "Ativo", null, null),
                habit(second, "Segundo ativo", null, null),
                habit(archived, "Arquivado", null, Instant.now().minusSeconds(60).toString()),
                log(log1, first, today(), "DONE", null, null),
                log(log2, first, today(), "DONE", null, null)));

        assertThat(outcomes(body)).containsExactly("APPLIED", "REFUSED", "APPLIED", "APPLIED", "REFUSED");
        assertThat(this.<String>read(body, "$.results[1].code")).isEqualTo("PLAN_LIMIT_ACTIVE_HABITS");
        assertThat(this.<Integer>read(body, "$.results[1].limit")).isEqualTo(1);
        assertThat(this.<String>read(body, "$.results[4].code")).isEqualTo("PLAN_LIMIT_DAILY_LOGS");
        assertThat(this.<Integer>read(body, "$.results[4].limit")).isEqualTo(1);
        assertThat(count("habit", account)).isEqualTo(2);
        assertThat(count("habit_log", account)).isEqualTo(1);

        // Reactivating the archived habit while another one is active is refused with the same code.
        String reactivate = postChangesBody(account, batch(habit(archived, "Arquivado", 1L, null)));
        assertThat(outcomes(reactivate)).containsExactly("REFUSED");
        assertThat(this.<String>read(reactivate, "$.results[0].code")).isEqualTo("PLAN_LIMIT_ACTIVE_HABITS");
        // Archiving the active one and retrying reactivates in a single change.
        assertThat(outcomes(postChangesBody(account,
                batch(habit(first, "Ativo", 1L, Instant.now().minusSeconds(5).toString()))))).containsExactly("APPLIED");
        String retry = postChangesBody(account, batch(habit(archived, "Arquivado", 1L, null)));
        assertThat(outcomes(retry)).containsExactly("APPLIED");
        assertThat(this.<Integer>read(retry, "$.results[0].version")).isEqualTo(2);
    }

    @Test
    void oneRefusedItemDoesNotUndoTheOthersInAMixedBatch() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        UUID okLog = UUID.randomUUID();
        UUID orphanLog = UUID.randomUUID();
        UUID futureLog = UUID.randomUUID();
        UUID badTimezone = UUID.randomUUID();

        String body = postChangesBody(account, batch(
                habit(habitId, "Leitura", null, null),
                habit(UUID.randomUUID(), "   ", null, null),
                log(okLog, habitId, today(), "DONE", null, null),
                log(orphanLog, UUID.randomUUID(), today(), "DONE", null, null),
                log(futureLog, habitId, today().plusDays(10), "DONE", null, null),
                logWithTimezone(badTimezone, habitId, today().minusDays(1), "Marte/Olimpo")));

        assertThat(outcomes(body)).containsExactly("APPLIED", "REFUSED", "APPLIED", "GONE", "REFUSED", "REFUSED");
        assertThat(this.<String>read(body, "$.results[1].code")).isEqualTo("VALIDATION_FAILED");
        assertThat(this.<String>read(body, "$.results[3].code")).isEqualTo("HABIT_REMOVED");
        assertThat(this.<String>read(body, "$.results[3].reason")).isEqualTo("DELETED");
        assertThat(this.<String>read(body, "$.results[4].code")).isEqualTo("LOG_DATE_TOO_FAR_IN_FUTURE");
        assertThat(this.<String>read(body, "$.results[5].code")).isEqualTo("INVALID_TIMEZONE");
        assertThat(count("habit", account)).isEqualTo(1);
        assertThat(count("habit_log", account)).isEqualTo(1);
    }

    @Test
    void rejectsEmptyAndOversizedBatches() throws Exception {
        Account account = createAccount();
        postChanges(account, "{\"items\":[]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        List<String> items = new ArrayList<>();
        for (int i = 0; i < 201; i++) items.add(deleteItem("HABIT_LOG", UUID.randomUUID(), null));
        postChanges(account, batch(items.toArray(String[]::new))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_BATCH_TOO_LARGE"));

        // Exactly 200 is accepted (deleting what does not exist is success).
        String body = postChangesBody(account, batch(items.subList(0, 200).toArray(String[]::new)));
        assertThat(this.<Integer>read(body, "$.results.length()")).isEqualTo(200);
        assertThat(outcomes(body)).containsOnly("APPLIED");
    }

    @Test
    void deletionsAreIdempotentAndRemovedEntitiesAreGone() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        postChangesBody(account, batch(habit(habitId, "Leitura", null, null),
                log(logId, habitId, today(), "DONE", null, null)));

        String deleteLog = postChangesBody(account, batch(deleteItem("HABIT_LOG", logId, 1L)));
        assertThat(outcomes(deleteLog)).containsExactly("APPLIED");
        assertThat(this.<Integer>read(deleteLog, "$.results[0].version")).isEqualTo(2);
        assertThat(count("habit_log", account)).isZero();
        long seqAfterDelete = accountSeq(account);

        String retry = postChangesBody(account, batch(deleteItem("HABIT_LOG", logId, 1L)));
        assertThat(outcomes(retry)).containsExactly("APPLIED");
        assertThat(accountSeq(account)).isEqualTo(seqAfterDelete);

        // Correcting a removed log, or creating it for a removed habit, says it is gone.
        String correct = postChangesBody(account, batch(log(logId, habitId, today(), "DONE", 1L, null)));
        assertThat(outcomes(correct)).containsExactly("GONE");
        assertThat(this.<String>read(correct, "$.results[0].reason")).isEqualTo("DELETED");

        // Stale delete of an existing habit conflicts; the current one deletes.
        postChangesBody(account, batch(habit(habitId, "Leitura 2", 1L, null)));
        assertThat(outcomes(postChangesBody(account, batch(deleteItem("HABIT", habitId, 1L)))))
                .containsExactly("CONFLICT");
        assertThat(outcomes(postChangesBody(account, batch(deleteItem("HABIT", habitId, 2L)))))
                .containsExactly("APPLIED");
        assertThat(outcomes(postChangesBody(account, batch(deleteItem("HABIT", habitId, 2L)))))
                .containsExactly("APPLIED");
        String update = postChangesBody(account, batch(habit(habitId, "Leitura 3", 2L, null),
                log(UUID.randomUUID(), habitId, today(), "DONE", null, null)));
        assertThat(outcomes(update)).containsExactly("GONE", "GONE");
        assertThat(this.<String>read(update, "$.results[1].reason")).isEqualTo("DELETED");

        // Creating it again with the same id (no base) is allowed and clears the marker.
        String recreate = postChangesBody(account, batch(habit(habitId, "Leitura de volta", null, null)));
        assertThat(outcomes(recreate)).containsExactly("APPLIED");
        assertThat(jdbc.queryForObject("select count(*) from app.sync_tombstone where account_id = ? and entity_id = ?",
                Integer.class, account.id(), habitId)).isZero();
    }

    @Test
    void hiddenHabitsAreGoneForEveryOperationAndChoicePendingRefusesWrites() throws Exception {
        Account account = createAccount();
        var started = subscriptionService.subscribe(account.id());
        UUID kept = UUID.randomUUID();
        UUID hidden = UUID.randomUUID();
        habitService.create(account.id(), habitData(kept, "Mantido"));
        habitService.create(account.id(), habitData(hidden, "Ocultado"));
        UUID hiddenLog = UUID.randomUUID();
        logService.upsert(account.id(), hidden, hiddenLog, logData(today()));
        subscriptionService.cancel(account.id());
        subscriptionService.processDueSubscriptions(
                subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt().plusSeconds(1));

        String pending = postChangesBody(account, batch(
                habit(UUID.randomUUID(), "Novo", null, null),
                log(UUID.randomUUID(), kept, today().minusDays(3), "DONE", null, null)));
        assertThat(outcomes(pending)).containsExactly("REFUSED", "REFUSED");
        assertThat(this.<String>read(pending, "$.results[0].code")).isEqualTo("ACTIVE_HABIT_CHOICE_REQUIRED");

        subscriptionService.chooseActiveHabit(account.id(), kept);

        String body = postChangesBody(account, batch(
                habit(hidden, "Ocultado", 1L, null),
                deleteItem("HABIT", hidden, null),
                log(UUID.randomUUID(), hidden, today().minusDays(3), "DONE", null, null),
                deleteItem("HABIT_LOG", hiddenLog, null)));
        assertThat(outcomes(body)).containsExactly("GONE", "GONE", "GONE", "GONE");
        assertThat(this.<List<String>>read(body, "$.results[*].reason")).containsOnly("HIDDEN");
        assertThat(count("habit", account)).isEqualTo(2);
    }

    @Test
    void logsOnArchivedHabitsFollowTheDeclarationMoment() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        Instant archivedAt = Instant.now().minusSeconds(3600);
        UUID before = UUID.randomUUID();
        UUID after = UUID.randomUUID();

        String body = postChangesBody(account, batch(
                habit(habitId, "Antigo", null, archivedAt.toString()),
                log(before, habitId, today().minusDays(2), "DONE", null, archivedAt.minusSeconds(600).toString()),
                log(after, habitId, today().minusDays(1), "DONE", null, archivedAt.plusSeconds(600).toString())));

        assertThat(outcomes(body)).containsExactly("APPLIED", "APPLIED", "REFUSED");
        assertThat(this.<String>read(body, "$.results[2].code")).isEqualTo("HABIT_ARCHIVED");
        assertThat(jdbc.queryForObject("select archived_at from app.habit where id = ?",
                java.sql.Timestamp.class, habitId).toInstant()).isEqualTo(archivedAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS));
    }

    @Test
    void migratesAYearOfLogsInTwoBatches() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        Instant archivedAt = Instant.now().minusSeconds(60);
        List<String> first = new ArrayList<>();
        first.add(habit(habitId, "Migrado", null, archivedAt.toString()));
        List<String> second = new ArrayList<>();
        for (int day = 0; day < 365; day++) {
            String item = log(UUID.randomUUID(), habitId, today().minusDays(day + 1), "DONE", null,
                    archivedAt.minusSeconds(3600L + day).toString());
            (first.size() < 200 ? first : second).add(item);
        }
        String one = postChangesBody(account, batch(first.toArray(String[]::new)));
        String two = postChangesBody(account, batch(second.toArray(String[]::new)));
        assertThat(outcomes(one)).containsOnly("APPLIED").hasSize(200);
        assertThat(outcomes(two)).containsOnly("APPLIED").hasSize(166);
        assertThat(count("habit_log", account)).isEqualTo(365);
        assertThat(accountSeq(account)).isEqualTo(366);
    }

    @Test
    void futureDeclarationIsLimitedToNow() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        postChangesBody(account, batch(habit(habitId, "Leitura", null, null),
                log(logId, habitId, today(), "DONE", null, Instant.now().plusSeconds(86400).toString())));
        Instant stored = jdbc.queryForObject("select declared_at from app.habit_log where id = ?",
                java.sql.Timestamp.class, logId).toInstant();
        assertThat(stored).isBefore(Instant.now().plusSeconds(5));
    }

    @Test
    void accountsAreIsolatedAndIdsOfOthersAreNeverTouched() throws Exception {
        Account owner = createAccount();
        Account stranger = createAccount();
        UUID habitId = UUID.randomUUID();
        postChangesBody(owner, batch(habit(habitId, "Privado", null, null)));

        String body = postChangesBody(stranger, batch(
                habit(habitId, "Invasor", null, null),
                deleteItem("HABIT", habitId, null),
                habit(habitId, "Invasor", 1L, null)));
        assertThat(outcomes(body)).containsExactly("REFUSED", "APPLIED", "GONE");
        assertThat(this.<String>read(body, "$.results[0].code")).isEqualTo("HABIT_ID_ALREADY_EXISTS");
        assertThat(jdbc.queryForObject("select name from app.habit where id = ?", String.class, habitId))
                .isEqualTo("Privado");
        assertThat(count("habit", stranger)).isZero();
    }

    @Test
    void twoBatchesOnTheSameHabitAndDayInTheFreePlanApplyExactlyOne() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        postChangesBody(account, batch(habit(habitId, "Leitura", null, null)));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                String json = batch(log(UUID.randomUUID(), habitId, today(), "DONE", null, null));
                futures.add(executor.submit(() -> {
                    start.await();
                    return postChangesBody(account, json);
                }));
            }
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> future : futures) outcomes.addAll(outcomes(future.get()));
            assertThat(outcomes).containsExactlyInAnyOrder("APPLIED", "REFUSED");
            assertThat(count("habit_log", account)).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void pushedChangesShowUpInTheFeedWithTheirChangeNumbers() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        postChangesBody(account, batch(habit(habitId, "Leitura", null, null),
                log(logId, habitId, today(), "DONE", null, null, "NOTIFICATION")));

        String feed = getChangesBody(account, "");
        assertThat(this.<List<String>>read(feed, "$.changes[*].id")).containsExactly(habitId.toString(), logId.toString());
        assertThat(this.<String>read(feed, "$.changes[1].log.source")).isEqualTo("NOTIFICATION");
        assertThat(this.<String>read(feed, "$.nextCursor")).isEqualTo("2");
    }

    // --- helpers ---

    private List<String> outcomes(String body) {
        int size = read(body, "$.results.length()");
        List<String> outcomes = new ArrayList<>();
        for (int i = 0; i < size; i++) outcomes.add(read(body, "$.results[" + i + "].outcome"));
        return outcomes;
    }

    private String batch(String... items) {
        return "{\"items\":[" + String.join(",", items) + "]}";
    }

    private String habit(UUID id, String name, Long base, String archivedAt) {
        return "{\"type\":\"HABIT\",\"op\":\"UPSERT\",\"id\":\"" + id + "\""
                + (base == null ? "" : ",\"baseVersion\":" + base)
                + ",\"habit\":{\"name\":\"" + name + "\",\"frequency\":\"DAILY\",\"daysOfWeek\":[],"
                + "\"startDate\":\"" + today() + "\""
                + (archivedAt == null ? "" : ",\"archivedAt\":\"" + archivedAt + "\"") + "}}";
    }

    private String log(UUID id, UUID habitId, LocalDate date, String status, Long base, String declaredAt) {
        return log(id, habitId, date, status, base, declaredAt, "ANDROID");
    }

    private String log(UUID id, UUID habitId, LocalDate date, String status, Long base, String declaredAt,
            String source) {
        return "{\"type\":\"HABIT_LOG\",\"op\":\"UPSERT\",\"id\":\"" + id + "\""
                + (base == null ? "" : ",\"baseVersion\":" + base)
                + ",\"log\":{\"habitId\":\"" + habitId + "\",\"date\":\"" + date + "\",\"timezone\":\"UTC\","
                + "\"status\":\"" + status + "\",\"source\":\"" + source + "\""
                + (declaredAt == null ? "" : ",\"declaredAt\":\"" + declaredAt + "\"") + "}}";
    }

    private String logWithTimezone(UUID id, UUID habitId, LocalDate date, String timezone) {
        return "{\"type\":\"HABIT_LOG\",\"op\":\"UPSERT\",\"id\":\"" + id + "\",\"log\":{\"habitId\":\"" + habitId
                + "\",\"date\":\"" + date + "\",\"timezone\":\"" + timezone + "\",\"status\":\"DONE\"}}";
    }

    private String deleteItem(String type, UUID id, Long base) {
        return "{\"type\":\"" + type + "\",\"op\":\"DELETE\",\"id\":\"" + id + "\""
                + (base == null ? "" : ",\"baseVersion\":" + base) + "}";
    }

    private int count(String table, Account account) {
        return jdbc.queryForObject("select count(*) from app." + table + " where account_id = ?", Integer.class,
                account.id());
    }

    private long accountSeq(Account account) {
        return jdbc.queryForObject("select change_seq from app.user_account where id = ?", Long.class, account.id());
    }

    private LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    private HabitService.HabitData habitData(UUID id, String name) {
        return new HabitService.HabitData(id, name, null, null, null, null, null, List.of(), null, null, today());
    }

    private HabitLogService.LogData logData(LocalDate date) {
        return new HabitLogService.LogData(date, "UTC", HabitLogStatus.DONE, null, null, null,
                HabitLogSource.WEB, null);
    }
}
