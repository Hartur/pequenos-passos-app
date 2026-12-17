package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.Habit;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.habit.HabitService;
import app.pequenos.passos.api.habitlog.HabitLogRepository;
import app.pequenos.passos.api.habitlog.HabitLogService;
import app.pequenos.passos.api.subscription.SubscriptionRepository;
import app.pequenos.passos.api.subscription.SubscriptionService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@TestPropertySource(properties = {
        "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "subscription.period=30d"
})
class SubscriptionIntegrationTests {
    @Autowired AuthService authService;
    @Autowired SubscriptionService subscriptionService;
    @Autowired SubscriptionRepository subscriptionRepository;
    @Autowired UserAccountRepository accountRepository;
    @Autowired HabitRepository habitRepository;
    @Autowired HabitService habitService;
    @Autowired HabitLogRepository logRepository;
    @Autowired HabitLogService logService;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void cancelCanBeResumedBeforePeriodEndWithoutCreatingAnotherSubscription() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);

        var canceled = subscriptionService.cancel(accountId);
        var resumed = subscriptionService.resume(accountId);

        assertThat(started.paymentSimulated()).isTrue();
        assertThat(started.paymentNotice()).contains("Nenhuma cobrança");
        assertThat(started.provider()).isEqualTo("simulated");
        assertThat(canceled.status().name()).isEqualTo("CANCELED");
        assertThat(resumed.status().name()).isEqualTo("ACTIVE");
        assertThat(resumed.cancelAtPeriodEnd()).isFalse();
        assertThat(subscriptionRepository.countByAccountId(accountId)).isEqualTo(1);
        assertThat(accountRepository.findById(accountId).orElseThrow().getPlan()).isEqualTo(AccountPlan.PREMIUM);
    }

    @Test
    void activeSimulatedSubscriptionRenewsContinuingFromPreviousPeriodEnd() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        Instant oldEnd = subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt();

        subscriptionService.processDueSubscriptions(oldEnd.plus(Duration.ofMinutes(40)));

        var renewed = subscriptionRepository.findById(started.id()).orElseThrow();
        assertThat(renewed.getStatus().name()).isEqualTo("ACTIVE");
        assertThat(renewed.getPeriodStartAt()).isEqualTo(oldEnd);
        assertThat(renewed.getPeriodEndAt()).isEqualTo(oldEnd.plus(Duration.ofDays(30)));
        assertThat(accountRepository.findById(accountId).orElseThrow().getPlan()).isEqualTo(AccountPlan.PREMIUM);
    }

    @Test
    void renewalAfterLongDowntimeCatchesUpToThePeriodContainingNow() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        Instant oldEnd = subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt();

        subscriptionService.processDueSubscriptions(oldEnd.plus(Duration.ofDays(65)));

        var renewed = subscriptionRepository.findById(started.id()).orElseThrow();
        assertThat(renewed.getStatus().name()).isEqualTo("ACTIVE");
        assertThat(renewed.getPeriodStartAt()).isEqualTo(oldEnd.plus(Duration.ofDays(60)));
        assertThat(renewed.getPeriodEndAt()).isEqualTo(oldEnd.plus(Duration.ofDays(90)));
    }

    @Test
    void renewalRechecksSubscriptionStateUnderLockInsteadOfUsingAlreadyLoadedData() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        Instant oldEnd = subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt();

        var concurrentTransaction = new TransactionTemplate(transactionManager);
        concurrentTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        transactionTemplate.executeWithoutResult(status -> {
            // Loads the subscription as ACTIVE into the persistence context, as a read before the lock would.
            assertThat(subscriptionRepository.findById(started.id()).orElseThrow().getStatus().name())
                    .isEqualTo("ACTIVE");
            // A concurrent cancellation commits in the database meanwhile, in its own transaction.
            concurrentTransaction.executeWithoutResult(concurrent -> jdbcTemplate.update(
                    "update app.subscription set status = 'CANCELED', cancel_at_period_end = true where id = ?",
                    started.id()));

            subscriptionService.processDueSubscriptions(oldEnd.plusSeconds(1));
        });

        var processed = subscriptionRepository.findById(started.id()).orElseThrow();
        assertThat(processed.getStatus().name()).isEqualTo("EXPIRED");
        assertThat(processed.getPeriodEndAt()).isEqualTo(oldEnd);
        assertThat(accountRepository.findById(accountId).orElseThrow().getPlan()).isEqualTo(AccountPlan.FREE);
    }

    @Test
    void downgradeChoiceHidesOtherHabitsAndRemovalDeletesOnlyHiddenHabitAndItsLogs() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        UUID keepId = UUID.randomUUID();
        UUID removeId = UUID.randomUUID();
        createHabitWithGoal(accountId, keepId, "Leitura");
        createHabitWithGoal(accountId, removeId, "Caminhada");
        UUID keepLog = addLog(accountId, keepId, LocalDate.now());
        UUID removeLog = addLog(accountId, removeId, LocalDate.now());
        // Another account, premium as well, whose habit must survive the removal of the first account's hidden habit.
        UUID otherAccountId = createAccount();
        subscriptionService.subscribe(otherAccountId);
        UUID otherHabitId = UUID.randomUUID();
        createHabitWithGoal(otherAccountId, otherHabitId, "Meditação");
        UUID otherLog = addLog(otherAccountId, otherHabitId, LocalDate.now());
        assertThat(goalHistoryCount(keepId)).isEqualTo(1);
        assertThat(goalHistoryCount(removeId)).isEqualTo(1);
        assertThat(goalHistoryCount(otherHabitId)).isEqualTo(1);

        subscriptionService.cancel(accountId);
        Instant expiredAt = subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt().plusSeconds(1);
        subscriptionService.processDueSubscriptions(expiredAt);

        assertThat(accountRepository.findById(accountId).orElseThrow().isActiveHabitChoicePending()).isTrue();
        assertThat(subscriptionService.getActiveHabitChoice(accountId).candidates()).hasSize(2);
        subscriptionService.chooseActiveHabit(accountId, keepId);

        Habit hidden = habitRepository.findById(removeId).orElseThrow();
        Instant removeAt = hidden.getRemovalScheduledAt();
        assertThat(hidden.getHiddenAt()).isNotNull();
        assertThat(hidden.getHiddenReason()).isEqualTo("PLAN_DOWNGRADE");
        assertThat(habitRepository.findById(keepId).orElseThrow().getRemovalScheduledAt()).isNull();
        assertThat(subscriptionService.getSubscription(accountId).hiddenHabitCount()).isEqualTo(1);
        assertThat(subscriptionService.getSubscription(accountId).removalAt()).isEqualTo(removeAt);
        ApiException duplicateChoice = org.junit.jupiter.api.Assertions.assertThrows(ApiException.class,
                () -> subscriptionService.chooseActiveHabit(accountId, removeId));
        assertThat(duplicateChoice.getCode()).isEqualTo("ACTIVE_HABIT_ALREADY_CHOSEN");
        assertThat(habitRepository.findByAccountIdAndHiddenAtIsNull(accountId))
                .extracting(Habit::getId).containsExactly(keepId);

        int removed = subscriptionService.processDueRemovals(removeAt.plusSeconds(1));

        assertThat(removed).isEqualTo(1);
        assertThat(habitRepository.existsById(keepId)).isTrue();
        assertThat(logRepository.existsById(keepLog)).isTrue();
        assertThat(goalHistoryCount(keepId)).isEqualTo(1);
        assertThat(habitRepository.existsById(removeId)).isFalse();
        assertThat(logRepository.existsById(removeLog)).isFalse();
        assertThat(goalHistoryCount(removeId)).isZero();
        assertThat(habitRepository.existsById(otherHabitId)).isTrue();
        assertThat(logRepository.existsById(otherLog)).isTrue();
        assertThat(goalHistoryCount(otherHabitId)).isEqualTo(1);
        assertThat(rowCount("app.habit", accountId)).isEqualTo(1);
        assertThat(rowCount("app.habit_log", accountId)).isEqualTo(1);
        assertThat(rowCount("app.habit_goal_history", accountId)).isEqualTo(1);
        assertThat(rowCount("app.habit", otherAccountId)).isEqualTo(1);
        assertThat(rowCount("app.habit_log", otherAccountId)).isEqualTo(1);
        assertThat(rowCount("app.habit_goal_history", otherAccountId)).isEqualTo(1);
        assertThat(rowCount("app.subscription", accountId)).isEqualTo(1);
        assertThat(accountRepository.findById(accountId).orElseThrow().getPlan()).isEqualTo(AccountPlan.FREE);
        assertThat(accountRepository.findById(otherAccountId).orElseThrow().getPlan()).isEqualTo(AccountPlan.PREMIUM);
    }

    @Test
    void whenChoiceIsNotMadeTheMostRecentlyLoggedHabitSurvivesAndNoHabitMeansNoPendingChoice() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        UUID olderId = UUID.randomUUID();
        UUID recentId = UUID.randomUUID();
        createHabit(accountId, olderId, "Hábito antigo");
        createHabit(accountId, recentId, "Hábito recente");
        UUID oldLogId = addLog(accountId, olderId, LocalDate.now().minusDays(3));
        UUID recentLogId = addLog(accountId, recentId, LocalDate.now());
        subscriptionService.cancel(accountId);
        Instant expiredAt = subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt().plusSeconds(1);
        subscriptionService.processDueSubscriptions(expiredAt);
        Instant removalAt = habitRepository.findById(olderId).orElseThrow().getRemovalScheduledAt();

        int removed = subscriptionService.processDueRemovals(removalAt.plusSeconds(1));

        assertThat(removed).isEqualTo(1);
        assertThat(habitRepository.findByAccountIdAndHiddenAtIsNull(accountId))
                .extracting(Habit::getId).containsExactly(recentId);
        assertThat(habitRepository.existsById(olderId)).isFalse();
        assertThat(logRepository.existsById(oldLogId)).isFalse();
        assertThat(logRepository.existsById(recentLogId)).isTrue();
        assertThat(accountRepository.findById(accountId).orElseThrow().isActiveHabitChoicePending()).isFalse();
    }

    @Test
    void premiumAccountWithoutHabitsExpiresToFreeWithoutPendingChoice() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        subscriptionService.cancel(accountId);
        Instant expiredAt = subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt().plusSeconds(1);

        subscriptionService.processDueSubscriptions(expiredAt);

        var account = accountRepository.findById(accountId).orElseThrow();
        assertThat(account.getPlan()).isEqualTo(AccountPlan.FREE);
        assertThat(account.isActiveHabitChoicePending()).isFalse();
    }

    @Test
    void premiumAccountWithOnlyArchivedHabitsDoesNotGetStuckWithoutChoiceCandidates() {
        UUID accountId = createAccount();
        var started = subscriptionService.subscribe(accountId);
        UUID archivedId = UUID.randomUUID();
        createHabit(accountId, archivedId, "Hábito arquivado");
        habitService.archive(accountId, archivedId);
        subscriptionService.cancel(accountId);
        Instant expiredAt = subscriptionRepository.findById(started.id()).orElseThrow().getPeriodEndAt().plusSeconds(1);

        subscriptionService.processDueSubscriptions(expiredAt);

        var account = accountRepository.findById(accountId).orElseThrow();
        Habit archived = habitRepository.findById(archivedId).orElseThrow();
        assertThat(account.getPlan()).isEqualTo(AccountPlan.FREE);
        assertThat(account.isActiveHabitChoicePending()).isFalse();
        assertThat(archived.getHiddenAt()).isNotNull();
        assertThat(subscriptionService.getActiveHabitChoice(accountId).candidates()).isEmpty();
        assertThat(archived.getRemovalScheduledAt()).isEqualTo(expiredAt.atZone(java.time.ZoneOffset.UTC)
                .plusMonths(3).toInstant());
    }

    private UUID createAccount() {
        String email = UUID.randomUUID() + "@example.com";
        authService.register(email, "SufficientPass123", null, null);
        return accountRepository.findByEmail(email).orElseThrow().getId();
    }

    private Habit createHabit(UUID accountId, UUID habitId, String name) {
        return habitService.create(accountId, new HabitService.HabitData(habitId, name, null, null, null,
                null, null, List.of(), null, null, LocalDate.now()));
    }

    private Habit createHabitWithGoal(UUID accountId, UUID habitId, String name) {
        return habitService.create(accountId, new HabitService.HabitData(habitId, name, null, null, "minutos",
                new java.math.BigDecimal("10"), null, List.of(), null, null, LocalDate.now()));
    }

    private int goalHistoryCount(UUID habitId) {
        return jdbcTemplate.queryForObject("select count(*) from app.habit_goal_history where habit_id = ?",
                Integer.class, habitId);
    }

    private int rowCount(String table, UUID accountId) {
        return jdbcTemplate.queryForObject("select count(*) from " + table + " where account_id = ?",
                Integer.class, accountId);
    }

    private UUID addLog(UUID accountId, UUID habitId, LocalDate date) {
        UUID logId = UUID.randomUUID();
        logService.upsert(accountId, habitId, logId, new HabitLogService.LogData(date, "UTC",
                HabitLogStatus.DONE, null, null, null, HabitLogSource.WEB, null));
        return logId;
    }
}
