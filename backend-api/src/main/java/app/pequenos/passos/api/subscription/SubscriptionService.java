package app.pequenos.passos.api.subscription;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.domain.subscription.SubscriptionPeriodPolicy;
import app.pequenos.passos.api.domain.subscription.SubscriptionStatus;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.Habit;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.sync.ChangeSequenceService;
import app.pequenos.passos.api.sync.SyncTombstoneRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SubscriptionService {
    public static final String PAYMENT_NOTICE = "O pagamento é simulado. Nenhuma cobrança é feita.";
    private static final Logger logger = LoggerFactory.getLogger(SubscriptionService.class);

    private final SubscriptionRepository subscriptionRepository;
    private final UserAccountRepository accountRepository;
    private final HabitRepository habitRepository;
    private final ChangeSequenceService changeSequence;
    private final SyncTombstoneRepository tombstones;
    private final PaymentGateway paymentGateway;
    private final Duration subscriptionPeriod;
    private final EntityManager entityManager;
    private final TransactionTemplate itemTransaction;
    private final SubscriptionPeriodPolicy periodPolicy = new SubscriptionPeriodPolicy();

    public SubscriptionService(SubscriptionRepository subscriptionRepository,
            UserAccountRepository accountRepository, HabitRepository habitRepository,
            PaymentGateway paymentGateway, Duration subscriptionPeriod, EntityManager entityManager,
            PlatformTransactionManager transactionManager, ChangeSequenceService changeSequence,
            SyncTombstoneRepository tombstones) {
        this.changeSequence = changeSequence;
        this.tombstones = tombstones;
        this.subscriptionRepository = subscriptionRepository;
        this.accountRepository = accountRepository;
        this.habitRepository = habitRepository;
        this.paymentGateway = paymentGateway;
        this.subscriptionPeriod = subscriptionPeriod;
        this.entityManager = entityManager;
        // Cada item das tarefas agendadas roda na própria transação: uma falha desfaz só aquele item
        // e os bloqueios da conta são liberados ao fim de cada item, não do lote inteiro.
        this.itemTransaction = new TransactionTemplate(transactionManager);
        this.itemTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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
                keep(candidate);
            } else {
                hide(candidate, now);
            }
        }
        account.setActiveHabitChoicePending(false);
    }

    /** Não é transacional: cada assinatura vencida é processada em uma transação própria. */
    public int processDueSubscriptions(Instant now) {
        List<UUID> dueIds = subscriptionRepository.findDueIds(
                List.of(SubscriptionStatus.ACTIVE, SubscriptionStatus.CANCELED), now);
        int processed = 0;
        for (UUID id : dueIds) {
            try {
                if (Boolean.TRUE.equals(itemTransaction.execute(status -> processDueSubscription(id, now)))) {
                    processed++;
                }
            } catch (RuntimeException e) {
                logger.warn("Falha ao processar o fim de período da assinatura {}", id, e);
            }
        }
        return processed;
    }

    /** Não é transacional: as remoções de cada conta são processadas em uma transação própria. */
    public int processDueRemovals(Instant now) {
        int removed = 0;
        for (UUID accountId : habitRepository.findAccountIdsWithDueRemoval(now)) {
            try {
                Integer count = itemTransaction.execute(status -> processDueRemovalsForAccount(accountId, now));
                if (count != null) removed += count;
            } catch (RuntimeException e) {
                logger.warn("Falha ao remover os hábitos vencidos da conta {}", accountId, e);
            }
        }
        return removed;
    }

    private int processDueRemovalsForAccount(UUID accountId, Instant now) {
        UserAccount account = accountRepository.findByIdForUpdate(accountId).orElse(null);
        if (account == null) return 0;
        List<Habit> due = habitRepository.findByAccountIdAndRemovalScheduledAtLessThanEqual(accountId, now);
        if (due.isEmpty()) return 0;

        if (account.isActiveHabitChoicePending()) {
            UUID keepId = habitRepository.findHabitToKeepWhenChoiceExpires(accountId).orElse(null);
            if (keepId != null) {
                for (Habit habit : habitRepository.findByAccountIdAndHiddenAtIsNull(accountId)) {
                    if (habit.getId().equals(keepId)) keep(habit);
                    else hide(habit, now);
                }
            } else {
                habitRepository.findByAccountIdAndHiddenAtIsNull(accountId)
                        .forEach(habit -> hide(habit, now));
            }
            account.setActiveHabitChoicePending(false);
        }

        List<Habit> hiddenDue = habitRepository.findByAccountIdAndHiddenAtIsNotNull(accountId).stream()
                .filter(habit -> habit.getRemovalScheduledAt() != null && !habit.getRemovalScheduledAt().isAfter(now))
                .toList();
        if (!hiddenDue.isEmpty()) {
            habitRepository.deleteAllInBatch(hiddenDue);
            return hiddenDue.size();
        }
        return 0;
    }

    private boolean processDueSubscription(UUID subscriptionId, Instant now) {
        // Mesma ordem de bloqueio de subscribe/cancel/resume: primeiro a conta, depois a assinatura.
        // Só o id da conta é lido antes do bloqueio, para não carregar a assinatura com dados antigos.
        UUID accountId = subscriptionRepository.findAccountIdById(subscriptionId).orElse(null);
        if (accountId == null) return false;
        UserAccount account = accountRepository.findByIdForUpdate(accountId).orElse(null);
        if (account == null) return false;
        Subscription subscription = subscriptionRepository.findByIdForUpdate(subscriptionId).orElse(null);
        if (subscription == null) return false;
        // Se a assinatura já estava no contexto de persistência, a consulta com bloqueio devolve a instância
        // gerenciada sem atualizar o estado. O refresh relê a linha já bloqueada antes de decidir.
        entityManager.refresh(subscription, LockModeType.PESSIMISTIC_WRITE);
        if (subscription.getStatus() == SubscriptionStatus.EXPIRED
                || subscription.getPeriodEndAt().isAfter(now)) return false;

        if (subscription.getStatus() == SubscriptionStatus.ACTIVE && !subscription.isCancelAtPeriodEnd()) {
            PaymentGateway.PaymentApproval approval = paymentGateway.approvePremiumSubscription(accountId);
            if (approval.approved()) {
                Instant start = periodPolicy.renewalStart(subscription.getPeriodEndAt(), now, subscriptionPeriod);
                subscription.renew(start, periodPolicy.endOfPeriod(start, subscriptionPeriod), now);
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
            allVisibleHabits.forEach(habit -> hide(habit, now));
            account.setActiveHabitChoicePending(false);
        } else {
            account.setActiveHabitChoicePending(true);
        }
    }

    private void restoreScheduledHabits(UUID accountId, Instant now) {
        for (Habit habit : habitRepository.findByAccountIdAndRemovalScheduledAtIsNotNull(accountId)) {
            boolean wasHidden = habit.isHidden();
            habit.restoreAfterPlanUpgrade(now);
            if (wasHidden) {
                // The habit and its logs reappear on the devices that already dropped them.
                habit.registerChange(changeSequence.next(accountId));
                tombstones.clear(accountId, SyncTombstoneRepository.HABIT, habit.getId());
                changeSequence.resendLogsOfHabit(accountId, habit.getId());
            }
        }
    }

    private void hide(Habit habit, Instant now) {
        habit.hideForPlanDowngrade(now);
        long seq = changeSequence.next(habit.getAccount().getId());
        habit.registerChange(seq);
        tombstones.record(habit.getAccount().getId(), SyncTombstoneRepository.HABIT, habit.getId(),
                SyncTombstoneRepository.HIDDEN, habit.getVersion(), seq);
    }

    private void keep(Habit habit) {
        habit.keepAfterPlanDowngrade();
        habit.registerChange(changeSequence.next(habit.getAccount().getId()));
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
