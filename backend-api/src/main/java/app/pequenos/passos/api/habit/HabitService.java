package app.pequenos.passos.api.habit;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.habit.HabitFrequency;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.domain.sync.VersionPolicy;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.plan.PlanLimitService;
import app.pequenos.passos.api.sync.ChangeSequenceService;
import app.pequenos.passos.api.sync.SyncTombstoneRepository;
import java.util.Map;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HabitService {
    private static final int ALL_DAYS_MASK = 0b1111111;

    private final HabitRepository habitRepository;
    private final HabitGoalHistoryRepository goalHistoryRepository;
    private final UserAccountRepository accountRepository;
    private final PlanLimitService planLimitService;
    private final ChangeSequenceService changeSequence;
    private final SyncTombstoneRepository tombstones;
    private final VersionPolicy versionPolicy = new VersionPolicy();

    public HabitService(HabitRepository habitRepository, HabitGoalHistoryRepository goalHistoryRepository,
            UserAccountRepository accountRepository, PlanLimitService planLimitService,
            ChangeSequenceService changeSequence, SyncTombstoneRepository tombstones) {
        this.changeSequence = changeSequence;
        this.tombstones = tombstones;
        this.habitRepository = habitRepository;
        this.goalHistoryRepository = goalHistoryRepository;
        this.accountRepository = accountRepository;
        this.planLimitService = planLimitService;
    }

    @Transactional(readOnly = true)
    public List<Habit> list(UUID accountId) {
        requireChoiceResolved(accountId);
        return habitRepository.findByAccountIdAndHiddenAtIsNullOrderByArchivedAtAscCreatedAtAsc(accountId);
    }

    @Transactional(readOnly = true)
    public Habit get(UUID accountId, UUID habitId) {
        requireChoiceResolved(accountId);
        return findOwnedHabit(accountId, habitId);
    }

    @Transactional
    public Habit create(UUID accountId, HabitData data) {
        AccountPlan plan = lockAccountAndGetPlan(accountId);
        UUID habitId = data.id() == null ? UUID.randomUUID() : data.id();
        if (habitRepository.existsById(habitId)) {
            throw new ApiException(HttpStatus.CONFLICT, "HABIT_ID_ALREADY_EXISTS",
                    "Não foi possível criar o hábito com o identificador informado.");
        }
        long activeCount = habitRepository.countByAccountIdAndArchivedAtIsNullAndHiddenAtIsNull(accountId);
        planLimitService.requireActiveHabitCapacity(plan, activeCount);
        Schedule schedule = validateSchedule(data.frequency(), data.daysOfWeek());
        UserAccount account = getAccount(accountId);
        Habit habit = new Habit(habitId, account, normalize(data.name()), normalizeNullable(data.description()),
                normalizeNullable(data.category()), normalizeNullable(data.unit()), data.goal(), schedule.frequency(),
                schedule.daysOfWeekMask(), normalizeNullable(data.context()), data.preferredTime(),
                data.startDate() == null ? LocalDate.now(ZoneId.of(account.getTimezone())) : data.startDate());
        habit.registerChange(changeSequence.next(accountId));
        tombstones.clear(accountId, SyncTombstoneRepository.HABIT, habitId);
        Habit saved = habitRepository.save(habit);
        if (saved.getGoal() != null) {
            goalHistoryRepository.save(new HabitGoalHistory(UUID.randomUUID(), saved, accountId, saved.getGoal(),
                    saved.getUnit(), saved.getCreatedAt()));
        }
        return saved;
    }

    @Transactional
    public Habit update(UUID accountId, UUID habitId, HabitData data) {
        lockAccountAndGetPlan(accountId);
        Habit habit = findOwnedHabitForUpdate(accountId, habitId);
        requireCurrentVersion(data.version(), habit);
        java.math.BigDecimal previousGoal = habit.getGoal();
        String previousUnit = habit.getUnit();
        Schedule schedule = validateSchedule(data.frequency(), data.daysOfWeek());
        habit.update(normalize(data.name()), normalizeNullable(data.description()), normalizeNullable(data.category()),
                normalizeNullable(data.unit()), data.goal(), schedule.frequency(), schedule.daysOfWeekMask(),
                normalizeNullable(data.context()), data.preferredTime(),
                data.startDate() == null ? habit.getStartDate() : data.startDate());
        habit.registerChange(changeSequence.next(accountId));
        if (!sameGoal(previousGoal, habit.getGoal()) || !Objects.equals(previousUnit, habit.getUnit())) {
            Instant changedAt = habit.getUpdatedAt();
            if (previousGoal != null) {
                goalHistoryRepository.closeCurrent(accountId, habitId, changedAt);
            }
            if (habit.getGoal() != null) {
                goalHistoryRepository.save(new HabitGoalHistory(UUID.randomUUID(), habit, accountId, habit.getGoal(),
                        habit.getUnit(), changedAt));
            }
        }
        return habit;
    }

    @Transactional
    public Habit archive(UUID accountId, UUID habitId) {
        lockAccountAndGetPlan(accountId);
        Habit habit = findOwnedHabitForUpdate(accountId, habitId);
        if (!habit.isArchived()) {
            habit.archive(Instant.now());
            habit.registerChange(changeSequence.next(accountId));
        }
        return habit;
    }

    @Transactional
    public Habit unarchive(UUID accountId, UUID habitId) {
        AccountPlan plan = lockAccountAndGetPlan(accountId);
        Habit habit = findOwnedHabitForUpdate(accountId, habitId);
        if (habit.isArchived()) {
            long activeCount = habitRepository.countByAccountIdAndArchivedAtIsNullAndHiddenAtIsNull(accountId);
            planLimitService.requireActiveHabitCapacity(plan, activeCount);
            habit.unarchive(Instant.now());
            habit.registerChange(changeSequence.next(accountId));
        }
        return habit;
    }

    @Transactional
    public void delete(UUID accountId, UUID habitId) {
        lockAccountAndGetPlan(accountId);
        Habit habit = findOwnedHabitForUpdate(accountId, habitId);
        tombstones.record(accountId, SyncTombstoneRepository.HABIT, habitId, SyncTombstoneRepository.DELETED,
                habit.getVersion() + 1, changeSequence.next(accountId));
        habitRepository.delete(habit);
    }

    private void requireCurrentVersion(Long expectedVersion, Habit habit) {
        if (versionPolicy.isStale(expectedVersion, habit.getVersion())) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "O hábito foi alterado em outro lugar. Atualize e tente novamente.",
                    Map.of("currentVersion", habit.getVersion()));
        }
    }

    private AccountPlan lockAccountAndGetPlan(UUID accountId) {
        AccountPlan plan = planLimitService.lockPlanForLimitCheck(accountId);
        UserAccount account = accountRepository.findById(accountId).orElseThrow(this::unauthorized);
        if (account.isActiveHabitChoicePending()) {
            throw new ApiException(HttpStatus.CONFLICT, "ACTIVE_HABIT_CHOICE_REQUIRED",
                    "Escolha um hábito para continuar usando o plano gratuito.");
        }
        return plan;
    }

    private void requireChoiceResolved(UUID accountId) {
        UserAccount account = accountRepository.findById(accountId).orElseThrow(this::unauthorized);
        if (account.isActiveHabitChoicePending()) {
            throw new ApiException(HttpStatus.CONFLICT, "ACTIVE_HABIT_CHOICE_REQUIRED",
                    "Escolha um hábito para continuar usando o plano gratuito.");
        }
    }

    private UserAccount getAccount(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow(this::unauthorized);
    }

    private Habit findOwnedHabit(UUID accountId, UUID habitId) {
        return habitRepository.findByIdAndAccountIdAndHiddenAtIsNull(habitId, accountId).orElseThrow(this::notFound);
    }

    private Habit findOwnedHabitForUpdate(UUID accountId, UUID habitId) {
        return habitRepository.findByIdAndAccountIdForUpdate(habitId, accountId).orElseThrow(this::notFound);
    }

    private Schedule validateSchedule(HabitFrequency frequency, List<Integer> daysOfWeek) {
        HabitFrequency resolvedFrequency = frequency == null ? HabitFrequency.DAILY : frequency;
        int mask = 0;
        if (daysOfWeek != null) {
            for (Integer day : daysOfWeek) {
                if (day == null || day < 1 || day > 7) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_HABIT_SCHEDULE",
                            "Os dias da semana devem usar números de 1 (segunda-feira) a 7 (domingo).");
                }
                int bit = 1 << (day - 1);
                if ((mask & bit) != 0) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_HABIT_SCHEDULE",
                            "Cada dia da semana pode ser informado apenas uma vez.");
                }
                mask |= bit;
            }
        }
        if (resolvedFrequency == HabitFrequency.DAILY) {
            return new Schedule(resolvedFrequency, (short) ALL_DAYS_MASK);
        }
        if (mask == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_HABIT_SCHEDULE",
                    "Informe ao menos um dia para a frequência escolhida.");
        }
        return new Schedule(resolvedFrequency, (short) mask);
    }

    private String normalize(String value) { return value.trim(); }

    private String normalizeNullable(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }

    private boolean sameGoal(java.math.BigDecimal first, java.math.BigDecimal second) {
        return first == null ? second == null : second != null && first.compareTo(second) == 0;
    }

    private ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "HABIT_NOT_FOUND", "O hábito solicitado não foi encontrado.");
    }

    public record HabitData(UUID id, String name, String description, String category, String unit,
            java.math.BigDecimal goal, HabitFrequency frequency, List<Integer> daysOfWeek, String context,
            java.time.LocalTime preferredTime, LocalDate startDate, Long version) {
        public HabitData(UUID id, String name, String description, String category, String unit,
                java.math.BigDecimal goal, HabitFrequency frequency, List<Integer> daysOfWeek, String context,
                java.time.LocalTime preferredTime, LocalDate startDate) {
            this(id, name, description, category, unit, goal, frequency, daysOfWeek, context, preferredTime,
                    startDate, null);
        }
    }
    private record Schedule(HabitFrequency frequency, short daysOfWeekMask) { }
}
