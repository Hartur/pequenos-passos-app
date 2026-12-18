package app.pequenos.passos.api.habitlog;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.habitlog.HabitLogPolicy;
import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.domain.sync.VersionPolicy;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.Habit;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.plan.PlanLimitService;
import app.pequenos.passos.api.sync.ChangeSequenceService;
import app.pequenos.passos.api.sync.SyncTombstoneRepository;
import java.util.Map;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.DateTimeException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HabitLogService {
    private final HabitLogRepository logRepository;
    private final HabitRepository habitRepository;
    private final UserAccountRepository accountRepository;
    private final PlanLimitService planLimitService;
    private final ChangeSequenceService changeSequence;
    private final SyncTombstoneRepository tombstones;
    private final HabitLogPolicy policy = new HabitLogPolicy();
    private final VersionPolicy versionPolicy = new VersionPolicy();

    public HabitLogService(HabitLogRepository logRepository, HabitRepository habitRepository,
            UserAccountRepository accountRepository, PlanLimitService planLimitService,
            ChangeSequenceService changeSequence, SyncTombstoneRepository tombstones) {
        this.changeSequence = changeSequence;
        this.tombstones = tombstones;
        this.logRepository = logRepository;
        this.habitRepository = habitRepository;
        this.accountRepository = accountRepository;
        this.planLimitService = planLimitService;
    }

    @Transactional(readOnly = true)
    public List<HabitLog> list(UUID accountId, UUID habitId, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE", "O início do período deve anteceder o fim.");
        }
        UserAccount account = findAccount(accountId);
        requireChoiceResolved(account);
        findOwnedHabit(accountId, habitId);
        return logRepository.findByAccountIdAndHabitIdAndRecordDateBetweenOrderByRecordDateAscCreatedAtAsc(
                accountId, habitId, from, to);
    }

    @Transactional
    public UpsertResult upsert(UUID accountId, UUID habitId, UUID logId, LogData data) {
        AccountPlan plan = planLimitService.lockPlanForLimitCheck(accountId);
        UserAccount account = findAccount(accountId);
        requireChoiceResolved(account);
        Habit habit = findOwnedHabitForUpdate(accountId, habitId);

        ZoneId zoneId = resolveZone(data.timezone(), account.getTimezone());
        // PostgreSQL keeps microseconds; truncating keeps the PUT response equal to what later reads return.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        try {
            policy.requireAllowedActivityDate(data.date(), now, zoneId);
        } catch (HabitLogPolicy.InvalidHabitLogDateException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LOG_DATE_TOO_FAR_IN_FUTURE", exception.getMessage());
        }

        HabitLogSource source = data.source() == null ? HabitLogSource.WEB : data.source();
        HabitLog existing = logRepository.findByIdAndAccountIdAndHabitId(logId, accountId, habitId).orElse(null);
        if (existing != null) {
            // Archived habits remain readable and their existing logs may be corrected, but no new log is accepted.
            if (versionPolicy.isStale(data.version(), existing.getVersion())) {
                throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                        "O registro foi alterado em outro lugar. Atualize e tente novamente.",
                        Map.of("currentVersion", existing.getVersion()));
            }
            if (!existing.getRecordDate().equals(data.date())) {
                long targetDayLogs = logRepository.countByAccountIdAndHabitIdAndRecordDateAndIdNot(
                        accountId, habitId, data.date(), logId);
                planLimitService.requireDailyLogCapacity(plan, targetDayLogs);
            }
            existing.update(data.date(), data.status(), data.quantity(), data.durationMinutes(),
                    normalizeObservation(data.observation()), data.occurredAt(), now);
            existing.registerChange(changeSequence.next(accountId));
            return new UpsertResult(existing, false);
        }

        if (logRepository.existsById(logId)) {
            throw logIdConflict();
        }
        Instant declaredAt = policy.resolveDeclaredAt(data.declaredAt(), now).truncatedTo(ChronoUnit.MICROS);
        if (habit.isArchived() && !policy.allowsNewLogOnArchivedHabit(declaredAt, habit.getArchivedAt())) {
            throw new ApiException(HttpStatus.CONFLICT, "HABIT_ARCHIVED", "Não é possível registrar um hábito arquivado.");
        }
        long existingLogs = logRepository.countByAccountIdAndHabitIdAndRecordDate(accountId, habitId, data.date());
        planLimitService.requireDailyLogCapacity(plan, existingLogs);
        HabitLog newLog = new HabitLog(logId, accountId, habit, data.date(), data.status(), data.quantity(),
                data.durationMinutes(), normalizeObservation(data.observation()), source, declaredAt, data.occurredAt());
        newLog.registerChange(changeSequence.next(accountId));
        tombstones.clear(accountId, SyncTombstoneRepository.HABIT_LOG, logId);
        try {
            return new UpsertResult(logRepository.saveAndFlush(newLog), true);
        } catch (DataIntegrityViolationException exception) {
            throw logIdConflict();
        }
    }

    @Transactional
    public void delete(UUID accountId, UUID habitId, UUID logId) {
        planLimitService.lockPlanForLimitCheck(accountId);
        UserAccount account = findAccount(accountId);
        requireChoiceResolved(account);
        Habit habit = findOwnedHabitForUpdate(accountId, habitId);
        HabitLog log = logRepository.findByIdAndAccountIdAndHabitId(logId, accountId, habitId)
                .orElseThrow(this::logNotFound);
        tombstones.record(accountId, SyncTombstoneRepository.HABIT_LOG, logId, SyncTombstoneRepository.DELETED,
                log.getVersion() + 1, changeSequence.next(accountId));
        logRepository.delete(log);
    }

    /** Whether the data describes what the log already is (declaredAt, timezone and source are not compared). */
    public boolean hasSameContent(HabitLog log, LogData data) {
        return log.getRecordDate().equals(data.date())
                && log.getStatus() == data.status()
                && (log.getQuantity() == null ? data.quantity() == null
                        : data.quantity() != null && log.getQuantity().compareTo(data.quantity()) == 0)
                && java.util.Objects.equals(log.getDurationMinutes(), data.durationMinutes())
                && java.util.Objects.equals(log.getObservation(), normalizeObservation(data.observation()))
                && java.util.Objects.equals(log.getOccurredAt(),
                        data.occurredAt() == null ? null : data.occurredAt().truncatedTo(ChronoUnit.MICROS));
    }

    private UserAccount findAccount(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow(this::unauthorized);
    }

    private Habit findOwnedHabit(UUID accountId, UUID habitId) {
        return habitRepository.findByIdAndAccountIdAndHiddenAtIsNull(habitId, accountId).orElseThrow(this::habitNotFound);
    }

    private Habit findOwnedHabitForUpdate(UUID accountId, UUID habitId) {
        return habitRepository.findByIdAndAccountIdForUpdate(habitId, accountId).orElseThrow(this::habitNotFound);
    }

    private void requireChoiceResolved(UserAccount account) {
        if (account.isActiveHabitChoicePending()) {
            throw new ApiException(HttpStatus.CONFLICT, "ACTIVE_HABIT_CHOICE_REQUIRED",
                    "Escolha um hábito para continuar usando o plano gratuito.");
        }
    }

    private ZoneId resolveZone(String requestedTimezone, String accountTimezone) {
        try {
            return ZoneId.of(requestedTimezone == null || requestedTimezone.isBlank()
                    ? accountTimezone : requestedTimezone);
        } catch (DateTimeException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIMEZONE", "O fuso horário informado é inválido.");
        }
    }

    private String normalizeObservation(String observation) {
        if (observation == null || observation.isBlank()) return null;
        return observation.trim();
    }

    private ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
    }

    private ApiException habitNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "HABIT_NOT_FOUND", "O hábito solicitado não foi encontrado.");
    }

    private ApiException logNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "HABIT_LOG_NOT_FOUND", "O registro solicitado não foi encontrado.");
    }

    private ApiException logIdConflict() {
        return new ApiException(HttpStatus.CONFLICT, "HABIT_LOG_ID_ALREADY_EXISTS",
                "O identificador do registro já está em uso.");
    }

    public record LogData(LocalDate date, String timezone, HabitLogStatus status, java.math.BigDecimal quantity,
            Integer durationMinutes, String observation, HabitLogSource source, Instant occurredAt, Instant declaredAt,
            Long version) {
        public LogData(LocalDate date, String timezone, HabitLogStatus status, java.math.BigDecimal quantity,
                Integer durationMinutes, String observation, HabitLogSource source, Instant occurredAt) {
            this(date, timezone, status, quantity, durationMinutes, observation, source, occurredAt, null, null);
        }
    }
    public record UpsertResult(HabitLog log, boolean created) { }
}
