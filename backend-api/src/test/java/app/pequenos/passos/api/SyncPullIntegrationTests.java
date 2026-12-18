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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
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
class SyncPullIntegrationTests extends SyncTestSupport {
    @Autowired SubscriptionService subscriptionService;
    @Autowired SubscriptionRepository subscriptionRepository;

    @Test
    void firstReadReturnsEverythingAndLaterReadsOnlyWhatChanged() throws Exception {
        Account account = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(account.id(), habitData(habitId, "Leitura"));
        UUID logId = UUID.randomUUID();
        logService.upsert(account.id(), habitId, logId, logData(today(), HabitLogSource.NOTIFICATION));

        String first = getChangesBody(account, "");
        assertThat(this.<Integer>read(first, "$.changes.length()")).isEqualTo(2);
        assertThat(this.<String>read(first, "$.changes[0].type")).isEqualTo("HABIT");
        assertThat(this.<String>read(first, "$.changes[0].habit.name")).isEqualTo("Leitura");
        assertThat(this.<Integer>read(first, "$.changes[0].version")).isEqualTo(1);
        assertThat(this.<String>read(first, "$.changes[1].type")).isEqualTo("HABIT_LOG");
        assertThat(this.<String>read(first, "$.changes[1].log.source")).isEqualTo("NOTIFICATION");
        assertThat(this.<Boolean>read(first, "$.changes[1].removed")).isFalse();
        assertThat(this.<String>read(first, "$.nextCursor")).isEqualTo("2");
        assertThat(this.<Boolean>read(first, "$.hasMore")).isFalse();
        assertThat(this.<Boolean>read(first, "$.resetRequired")).isFalse();
        assertThat(this.<String>read(first, "$.account.plan")).isEqualTo("FREE");
        assertThat(this.<Integer>read(first, "$.account.limits.activeHabits")).isEqualTo(1);
        assertThat(this.<Integer>read(first, "$.account.limits.dailyLogsPerHabit")).isEqualTo(1);
        assertThat(this.<Boolean>read(first, "$.account.activeHabitChoicePending")).isFalse();
        assertThat(this.<Integer>read(first, "$.account.hiddenHabitCount")).isZero();

        String empty = getChangesBody(account, "?cursor=2");
        assertThat(this.<Integer>read(empty, "$.changes.length()")).isZero();
        assertThat(this.<String>read(empty, "$.nextCursor")).isEqualTo("2");
        assertThat(this.<String>read(empty, "$.account.plan")).isEqualTo("FREE");

        habitService.update(account.id(), habitId, habitData(habitId, "Leitura 2"));
        String changed = getChangesBody(account, "?cursor=2");
        assertThat(this.<Integer>read(changed, "$.changes.length()")).isEqualTo(1);
        assertThat(this.<String>read(changed, "$.changes[0].habit.name")).isEqualTo("Leitura 2");
        assertThat(this.<Integer>read(changed, "$.changes[0].version")).isEqualTo(2);
        assertThat(this.<Integer>read(changed, "$.changes[0].changeSeq")).isEqualTo(3);
    }

    @Test
    void paginationNeverSkipsOrRepeatsAndOrdersByChangeNumber() throws Exception {
        Account account = createAccount();
        upgrade(account);
        UUID habitId = UUID.randomUUID();
        habitService.create(account.id(), habitData(habitId, "Leitura"));
        Set<String> expected = new HashSet<>();
        expected.add(habitId.toString());
        for (int day = 0; day < 12; day++) {
            UUID logId = UUID.randomUUID();
            logService.upsert(account.id(), habitId, logId, logData(today().minusDays(day), HabitLogSource.ANDROID));
            expected.add(logId.toString());
        }

        List<String> seen = new ArrayList<>();
        List<Integer> seqs = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        boolean more = true;
        while (more) {
            String body = getChangesBody(account, "?limit=5" + (cursor == null ? "" : "&cursor=" + cursor));
            int size = read(body, "$.changes.length()");
            for (int i = 0; i < size; i++) {
                seen.add(read(body, "$.changes[" + i + "].id"));
                seqs.add(read(body, "$.changes[" + i + "].changeSeq"));
            }
            more = read(body, "$.hasMore");
            if (more) assertThat(size).isEqualTo(5);
            cursor = read(body, "$.nextCursor");
            pages++;
        }
        assertThat(pages).isEqualTo(3);
        assertThat(seen).hasSize(13).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(expected);
        assertThat(seqs).isSorted();
        assertThat(cursor).isEqualTo("13");
    }

    @Test
    void cursorPassesNumbersOfHiddenRowsAndNeverMovesBack() throws Exception {
        Account account = createAccount();
        habitService.create(account.id(), habitData(UUID.randomUUID(), "A"));
        String ahead = getChangesBody(account, "?cursor=99");
        assertThat(this.<Integer>read(ahead, "$.changes.length()")).isZero();
        assertThat(this.<String>read(ahead, "$.nextCursor")).isEqualTo("99");
    }

    @Test
    void deletionsAreSentAsRemovalsAndLogsOfDeletedHabitsAreNot() throws Exception {
        Account account = createAccount();
        upgrade(account);
        UUID habitId = UUID.randomUUID();
        UUID otherHabit = UUID.randomUUID();
        habitService.create(account.id(), habitData(habitId, "Leitura"));
        habitService.create(account.id(), habitData(otherHabit, "Outro"));
        UUID logId = UUID.randomUUID();
        UUID doomedLog = UUID.randomUUID();
        logService.upsert(account.id(), habitId, logId, logData(today(), HabitLogSource.WEB));
        logService.upsert(account.id(), otherHabit, doomedLog, logData(today(), HabitLogSource.WEB));
        String before = getChangesBody(account, "");
        String cursor = read(before, "$.nextCursor");

        logService.delete(account.id(), habitId, logId);
        habitService.delete(account.id(), otherHabit);

        String body = getChangesBody(account, "?cursor=" + cursor);
        assertThat(this.<Integer>read(body, "$.changes.length()")).isEqualTo(2);
        assertThat(this.<String>read(body, "$.changes[0].type")).isEqualTo("HABIT_LOG");
        assertThat(this.<String>read(body, "$.changes[0].id")).isEqualTo(logId.toString());
        assertThat(this.<Boolean>read(body, "$.changes[0].removed")).isTrue();
        assertThat(this.<String>read(body, "$.changes[0].reason")).isEqualTo("DELETED");
        assertThat(this.<String>read(body, "$.changes[1].id")).isEqualTo(otherHabit.toString());
        assertThat(this.<String>read(body, "$.changes[1].reason")).isEqualTo("DELETED");

        // From the beginning: the surviving habit plus the two removal markers; nothing of the deleted habit's logs.
        String all = getChangesBody(account, "");
        List<String> ids = read(all, "$.changes[*].id");
        assertThat(ids).containsExactlyInAnyOrder(habitId.toString(), logId.toString(), otherHabit.toString());
        assertThat(ids).doesNotContain(doomedLog.toString());
    }

    @Test
    void hiddenHabitsAreSentAsHiddenRemovalAndReturnWhenResubscribing() throws Exception {
        Account account = createAccount();
        var started = subscriptionService.subscribe(account.id());
        UUID kept = UUID.randomUUID();
        UUID hidden = UUID.randomUUID();
        habitService.create(account.id(), habitData(kept, "Mantido"));
        habitService.create(account.id(), habitData(hidden, "Ocultado"));
        UUID hiddenLog = UUID.randomUUID();
        logService.upsert(account.id(), hidden, hiddenLog, logData(today(), HabitLogSource.WEB));
        subscriptionService.cancel(account.id());
        subscriptionService.processDueSubscriptions(
                subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt().plusSeconds(1));

        // The choice is pending: habit endpoints are blocked, the sync feed is not.
        String pending = getChangesBody(account, "");
        assertThat(this.<Boolean>read(pending, "$.account.activeHabitChoicePending")).isTrue();
        assertThat(this.<String>read(pending, "$.account.plan")).isEqualTo("FREE");
        getChanges(account, "").andExpect(status().isOk());

        subscriptionService.chooseActiveHabit(account.id(), kept);

        String after = getChangesBody(account, "");
        List<String> ids = read(after, "$.changes[*].id");
        assertThat(ids).contains(kept.toString(), hidden.toString()).doesNotContain(hiddenLog.toString());
        assertThat(this.<List<String>>read(after, "$.changes[?(@.id=='" + hidden + "')].reason")).containsExactly("HIDDEN");
        assertThat(this.<List<Boolean>>read(after, "$.changes[?(@.id=='" + hidden + "')].removed")).containsExactly(true);
        assertThat(this.<Boolean>read(after, "$.account.activeHabitChoicePending")).isFalse();
        assertThat(this.<Integer>read(after, "$.account.hiddenHabitCount")).isEqualTo(1);
        assertThat(this.<String>read(after, "$.account.removalAt")).isNotNull();
        String cursor = read(after, "$.nextCursor");

        subscriptionService.subscribe(account.id());

        String resent = getChangesBody(account, "?cursor=" + cursor);
        List<String> resentIds = read(resent, "$.changes[*].id");
        assertThat(resentIds).containsExactlyInAnyOrder(hidden.toString(), hiddenLog.toString());
        assertThat(this.<List<Boolean>>read(resent, "$.changes[*].removed")).containsOnly(false);
        assertThat(this.<Integer>read(resent, "$.account.hiddenHabitCount")).isZero();
    }

    @Test
    void cursorOlderThanThePurgedRetentionRequiresAReset() throws Exception {
        Account account = createAccount();
        habitService.create(account.id(), habitData(UUID.randomUUID(), "A"));
        jdbc.update("update app.user_account set sync_purged_through_seq = 10 where id = ?", account.id());

        String stale = getChangesBody(account, "?cursor=3");
        assertThat(this.<Boolean>read(stale, "$.resetRequired")).isTrue();
        assertThat(this.<Integer>read(stale, "$.changes.length()")).isZero();
        assertThat(this.<Boolean>read(stale, "$.hasMore")).isFalse();
        assertThat(this.<String>read(stale, "$.account.plan")).isEqualTo("FREE");

        assertThat(this.<Boolean>read(getChangesBody(account, "?cursor=10"), "$.resetRequired")).isFalse();
        // Without a cursor the device starts over, which is what a reset asks for.
        String fresh = getChangesBody(account, "");
        assertThat(this.<Boolean>read(fresh, "$.resetRequired")).isFalse();
        assertThat(this.<Integer>read(fresh, "$.changes.length()")).isEqualTo(1);
    }

    @Test
    void invalidLimitAndCursorAreRejected() throws Exception {
        Account account = createAccount();
        getChanges(account, "?limit=501").andExpect(status().isBadRequest());
        getChanges(account, "?limit=0").andExpect(status().isBadRequest());
        getChanges(account, "?cursor=abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        getChanges(account, "?cursor=-1").andExpect(status().isBadRequest());
        getChanges(account, "?limit=500").andExpect(status().isOk());
    }

    @Test
    void requiresAuthenticationAndAccountsAreIsolated() throws Exception {
        Account owner = createAccount();
        Account stranger = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(owner.id(), habitData(habitId, "Privado"));
        logService.upsert(owner.id(), habitId, UUID.randomUUID(), logData(today(), HabitLogSource.WEB));
        habitService.delete(owner.id(), habitId);

        String body = getChangesBody(stranger, "");
        assertThat(this.<Integer>read(body, "$.changes.length()")).isZero();
        assertThat(this.<String>read(body, "$.nextCursor")).isEqualTo("0");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/sync/changes"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void concurrentWritersNeverMakeAReaderSkipAChange() throws Exception {
        Account account = createAccount();
        upgrade(account);
        UUID habitId = UUID.randomUUID();
        habitService.create(account.id(), habitData(habitId, "Leitura"));
        int writers = 4;
        int logsPerWriter = 12;
        Set<String> written = java.util.concurrent.ConcurrentHashMap.newKeySet();
        AtomicBoolean writing = new AtomicBoolean(true);
        ExecutorService executor = Executors.newFixedThreadPool(writers + 1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int writer = 0; writer < writers; writer++) {
                int offset = writer * logsPerWriter;
                futures.add(executor.submit(() -> {
                    for (int i = 0; i < logsPerWriter; i++) {
                        UUID logId = UUID.randomUUID();
                        logService.upsert(account.id(), habitId, logId, logData(today().minusDays(offset + i),
                                HabitLogSource.ANDROID));
                        written.add(logId.toString());
                    }
                }));
            }
            Future<Set<String>> reader = executor.submit(() -> {
                Set<String> seen = new HashSet<>();
                String cursor = "0";
                long previous = 0;
                boolean lastRound = false;
                while (true) {
                    String body = getChangesBody(account, "?limit=7&cursor=" + cursor);
                    int size = read(body, "$.changes.length()");
                    for (int i = 0; i < size; i++) {
                        seen.add(read(body, "$.changes[" + i + "].id"));
                        long seq = ((Number) read(body, "$.changes[" + i + "].changeSeq")).longValue();
                        assertThat(seq).isGreaterThan(previous);
                        previous = seq;
                    }
                    cursor = read(body, "$.nextCursor");
                    boolean more = read(body, "$.hasMore");
                    if (!more) {
                        if (lastRound) return seen;
                        if (!writing.get()) lastRound = true;
                    }
                }
            });
            for (Future<?> future : futures) future.get();
            writing.set(false);
            Set<String> seen = reader.get();
            assertThat(seen).containsAll(written);
            assertThat(written).hasSize(writers * logsPerWriter);
        } finally {
            executor.shutdownNow();
        }
    }

    private LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    private HabitService.HabitData habitData(UUID id, String name) {
        return new HabitService.HabitData(id, name, null, null, null, null, null, List.of(), null, null, today());
    }

    private HabitLogService.LogData logData(LocalDate date, HabitLogSource source) {
        return new HabitLogService.LogData(date, "UTC", HabitLogStatus.DONE, null, null, null, source, null,
                Instant.now(), null);
    }
}
