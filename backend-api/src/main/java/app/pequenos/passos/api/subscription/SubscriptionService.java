package app.pequenos.passos.api.subscription;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.domain.subscription.SubscriptionPeriodPolicy;
import app.pequenos.passos.api.domain.subscription.SubscriptionStatus;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.Habit;
import app.pequenos.passos.api.habit.HabitRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubscriptionService {
    public static final String PAYMENT_NOTICE = "O pagamento é simulado. Nenhuma cobrança é feita.";

    private final SubscriptionRepository subscriptionRepository;
    private final UserAccountRepository accountRepository;
    private final HabitRepository habitRepository;
    private final PaymentGateway paymentGateway;
    private final Duration subscriptionPeriod;
    private final SubscriptionPeriodPolicy periodPolicy = new SubscriptionPeriodPolicy();

    public SubscriptionService(SubscriptionRepository subscriptionRepository,
            UserAccountRepository accountRepository, HabitRepository habitRepository,
            PaymentGateway paymentGateway, Duration subscriptionPeriod) {
        this.subscriptionRepository = subscriptionRepository;
        this.accountRepository = accountRepository;
        this.habitRepository = habitRepository;
        this.paymentGateway = paymentGateway;
        this.subscriptionPeriod = subscriptionPeriod;
    }

    @Transactional(readOnly = true)
    public SubscriptionResponse getSubscription(UUID accountId) {
        Subscription subscription = subscriptionRepository.findFirstByAccountIdOrderByCreatedAtDesc(accountId)
                .orElse(null);
        return toResponse(subscription, accountId);
    }

    @Transactional
    public SubscriptionResponse subscribe(UUID accountId) {
        Instant now = Instant.now();
        UserAccount account = lockAccount(accountId);
        Subscription current = subscriptionRepository.findFirstByAccountIdOrderByCreatedAtDesc(accountId)
                .orElse(null);

        if (current != null && current.getStatus() != SubscriptionStatus.EXPIRED
                && !current.getPeriodEndAt().isAfter(now)) {
            processDueSubscription(current.getId(), now);
            current = subscriptionRepository.findFirstByAccountIdOrderByCreatedAtDesc(accountId).orElse(null);
        }
        if (current != null && current.getStatus() != SubscriptionStatus.EXPIRED
                && current.getPeriodEndAt().isAfter(now)) {
            if (current.getStatus() == SubscriptionStatus.CANCELED) current.resume(now);
            account.changePlan(AccountPlan.PREMIUM);
            restoreScheduledHabits(accountId, now);
            return toResponse(current, accountId);
        }

        PaymentGateway.PaymentApproval approval = paymentGateway.approvePremiumSubscription(accountId);
        if (!approval.approved()) {
            throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "PREMIUM_PAYMENT_NOT_APPROVED",
                    "Não foi possível aprovar a assinatura premium.");
        }
        account.changePlan(AccountPlan.PREMIUM);
        account.setActiveHabitChoicePending(false);
        restoreScheduledHabits(accountId, now);
        Subscription created = new Subscription(UUID.randomUUID(), account, approval.provider(), now,
                periodPolicy.endOfPeriod(now, subscriptionPeriod));
        return toResponse(subscriptionRepository.save(created), accountId);
    }

    @Transactional
    public SubscriptionResponse cancel(UUID accountId) {
        Instant now = Instant.now();
        UserAccount account = lockAccount(accountId);
        Subscription current = requireCurrent(accountId);
        if (!current.getPeriodEndAt().isAfter(now)) {
            throw subscriptionConflict("SUBSCRIPTION_PERIOD_ENDED", "O período da assinatura já terminou.");
        }
        if (current.getStatus() == SubscriptionStatus.CANCELED) return toResponse(current, accountId);
        if (current.getStatus() != SubscriptionStatus.ACTIVE || account.getPlan() != AccountPlan.PREMIUM) {
            throw subscriptionConflict("SUBSCRIPTION_NOT_ACTIVE", "Não há uma assinatura premium ativa para cancelar.");
        }
        current.cancelAtPeriodEnd(now);
        return toResponse(current, accountId);
    }

    @Transactional
    public SubscriptionResponse resume(UUID accountId) {
        Instant now = Instant.now();
        UserAccount account = lockAccount(accountId);
        Subscription current = requireCurrent(accountId);
        if (current.getStatus() != SubscriptionStatus.CANCELED
                || !current.getPeriodEndAt().isAfter(now)
                || account.getPlan() != AccountPlan.PREMIUM) {
            throw subscriptionConflict("SUBSCRIPTION_NOT_RESUMABLE", "A assinatura não pode ser retomada neste momento.");
        }
        current.resume(now);
        return toResponse(current, accountId);
    }

    @Transactional(readOnly = true)
    public ActiveHabitChoiceResponse getActiveHabitChoice(UUID accountId) {
        UserAccount account = accountRepository.findById(accountId).orElseThrow(this::unauthorized);
        if (!account.isActiveHabitChoicePending()) {
            return new ActiveHabitChoiceResponse(false, null, List.of());
        }
        List<ActiveHabitCandidate> candidates = habitRepository.findActiveHabitCandidates(accountId);
        Instant removalAt = candidates.stream().map(ActiveHabitCandidate::removalScheduledAt)
                .filter(value -> value != null).findFirst().orElse(null);
        return new ActiveHabitChoiceResponse(true, removalAt, candidates);
    }

    @Transactional
    public void chooseActiveHabit(UUID accountId, UUID habitId) {
        Instant now = Instant.now();
        UserAccount account = lockAccount(accountId);
        if (!account.isActiveHabitChoicePending()) {
            throw subscriptionConflict("ACTIVE_HABIT_ALREADY_CHOSEN", "A escolha do hábito já foi concluída.");
        }
        Habit selected = habitRepository.findByIdAndAccountIdAndArchivedAtIsNullAndHiddenAtIsNull(habitId, accountId)
                .orElseThrow(this::habitNotFound);
        List<Habit> candidates = habitRepository.findByAccountIdAndHiddenAtIsNull(accountId);
        for (Habit candidate : candidates) {
            if (candidate.getId().equals(selected.getId())) {
                candidate.keepAfterPlanDowngrade();
            } else {
                candidate.hideForPlanDowngrade(now);
            }
        }
        account.setActiveHabitChoicePending(false);
    }

    @Transactional
    public int processDueSubscriptions(Instant now) {
        List<UUID> dueIds = subscriptionRepository.findDueIds(
                List.of(SubscriptionStatus.ACTIVE, SubscriptionStatus.CANCELED), now);
        int processed = 0;
        for (UUID id : dueIds) {
            if (processDueSubscription(id, now)) processed++;
        }
        return processed;
    }

    @Transactional
    public int processDueRemovals(Instant now) {
        int removed = 0;
        for (UUID accountId : habitRepository.findAccountIdsWithDueRemoval(now)) {
            UserAccount account = accountRepository.findByIdForUpdate(accountId).orElse(null);
            if (account == null) continue;
            List<Habit> due = habitRepository.findByAccountIdAndRemovalScheduledAtLessThanEqual(accountId, now);
            if (due.isEmpty()) continue;

            if (account.isActiveHabitChoicePending()) {
                UUID keepId = habitRepository.findHabitToKeepWhenChoiceExpires(accountId).orElse(null);
                if (keepId != null) {
                    for (Habit habit : habitRepository.findByAccountIdAndHiddenAtIsNull(accountId)) {
                        if (habit.getId().equals(keepId)) habit.keepAfterPlanDowngrade();
                        else habit.hideForPlanDowngrade(now);
                    }
                } else {
                    habitRepository.findByAccountIdAndHiddenAtIsNull(accountId)
                            .forEach(habit -> habit.hideForPlanDowngrade(now));
                }
                account.setActiveHabitChoicePending(false);
            }

            List<Habit> hiddenDue = habitRepository.findByAccountIdAndHiddenAtIsNotNull(accountId).stream()
                    .filter(habit -> habit.getRemovalScheduledAt() != null && !habit.getRemovalScheduledAt().isAfter(now))
                    .toList();
            if (!hiddenDue.isEmpty()) {
                habitRepository.deleteAllInBatch(hiddenDue);
                removed += hiddenDue.size();
            }
        }
        return removed;
    }

    private boolean processDueSubscription(UUID subscriptionId, Instant now) {
        Subscription unlocked = subscriptionRepository.findById(subscriptionId).orElse(null);
        if (unlocked == null) return false;
        UUID accountId = unlocked.getAccount().getId();
        UserAccount account = accountRepository.findByIdForUpdate(accountId).orElse(null);
        if (account == null) return false;
        Subscription subscription = subscriptionRepository.findByIdForUpdate(subscriptionId).orElse(null);
        if (subscription == null || subscription.getStatus() == SubscriptionStatus.EXPIRED
                || subscription.getPeriodEndAt().isAfter(now)) return false;

        if (subscription.getStatus() == SubscriptionStatus.ACTIVE && !subscription.isCancelAtPeriodEnd()) {
            PaymentGateway.PaymentApproval approval = paymentGateway.approvePremiumSubscription(accountId);
            if (approval.approved()) {
                subscription.renew(now, periodPolicy.endOfPeriod(now, subscriptionPeriod), now);
                return true;
            }
        }

        subscription.expire(now);
        applyDowngrade(account, now);
        return true;
    }

    private void applyDowngrade(UserAccount account, Instant now) {
        account.changePlan(AccountPlan.FREE);
        List<Habit> allVisibleHabits = habitRepository.findByAccountIdAndHiddenAtIsNull(account.getId());
        if (allVisibleHabits.isEmpty()) {
            account.setActiveHabitChoicePending(false);
            return;
        }
        Instant removalDate = periodPolicy.removalDate(now);
        allVisibleHabits.forEach(habit -> habit.scheduleRemoval(removalDate));
        List<Habit> activeHabits = habitRepository.findByAccountIdAndArchivedAtIsNullAndHiddenAtIsNull(account.getId());
        if (activeHabits.isEmpty()) {
            allVisibleHabits.forEach(habit -> habit.hideForPlanDowngrade(now));
            account.setActiveHabitChoicePending(false);
        } else {
            account.setActiveHabitChoicePending(true);
        }
    }

    private void restoreScheduledHabits(UUID accountId, Instant now) {
        habitRepository.findByAccountIdAndRemovalScheduledAtIsNotNull(accountId)
                .forEach(habit -> habit.restoreAfterPlanUpgrade(now));
    }

    private UserAccount lockAccount(UUID accountId) {
        return accountRepository.findByIdForUpdate(accountId).orElseThrow(this::unauthorized);
    }

    private Subscription requireCurrent(UUID accountId) {
        return subscriptionRepository.findFirstByAccountIdOrderByCreatedAtDesc(accountId)
                .orElseThrow(() -> subscriptionConflict("SUBSCRIPTION_NOT_FOUND", "Nenhuma assinatura foi encontrada."));
    }

    private SubscriptionResponse toResponse(Subscription subscription, UUID accountId) {
        List<Habit> hiddenHabits = habitRepository.findByAccountIdAndHiddenAtIsNotNull(accountId);
        Instant removalAt = hiddenHabits.stream().map(Habit::getRemovalScheduledAt)
                .filter(value -> value != null).min(Instant::compareTo).orElse(null);
        if (subscription == null) {
            return new SubscriptionResponse(null, null, null, null, null, null, true, hiddenHabits.size(), removalAt,
                    PAYMENT_NOTICE);
        }
        return new SubscriptionResponse(subscription.getId(), subscription.getStatus(), subscription.getProvider(),
                subscription.getPeriodStartAt(), subscription.getPeriodEndAt(), subscription.isCancelAtPeriodEnd(),
                true, hiddenHabits.size(), removalAt, PAYMENT_NOTICE);
    }

    private ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
    }

    private ApiException habitNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "HABIT_NOT_FOUND", "O hábito escolhido não foi encontrado.");
    }

    private ApiException subscriptionConflict(String code, String detail) {
        return new ApiException(HttpStatus.CONFLICT, code, detail);
    }

    public record SubscriptionResponse(UUID id, SubscriptionStatus status, String provider,
            Instant periodStartAt, Instant periodEndAt, Boolean cancelAtPeriodEnd,
            boolean paymentSimulated, int hiddenHabitCount, Instant removalAt, String paymentNotice) { }

    public record ActiveHabitChoiceResponse(boolean pending, Instant removalAt,
            List<ActiveHabitCandidate> candidates) { }
}
