package app.pequenos.passos.api.sync;

import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.Habit;
import app.pequenos.passos.api.habit.HabitController;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.habit.HabitService;
import app.pequenos.passos.api.habitlog.HabitLog;
import app.pequenos.passos.api.habitlog.HabitLogController;
import app.pequenos.passos.api.habitlog.HabitLogRepository;
import app.pequenos.passos.api.habitlog.HabitLogService;
import app.pequenos.passos.api.plan.PlanLimitService;
import app.pequenos.passos.api.sync.SyncPush.EntityType;
import app.pequenos.passos.api.sync.SyncPush.HabitFields;
import app.pequenos.passos.api.sync.SyncPush.Item;
import app.pequenos.passos.api.sync.SyncPush.ItemResult;
import app.pequenos.passos.api.sync.SyncPush.LogFields;
import app.pequenos.passos.api.sync.SyncPush.Operation;
import app.pequenos.passos.api.sync.SyncPush.Outcome;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Applies a batch of device changes. Each item runs in its own transaction, in the order sent, with the account row
 * locked and the same services (and therefore the same limits and validations) as the single-item endpoints. A
 * refused item rolls back only itself. Repeating an item that was already applied answers {@code APPLIED}.
 */
@Service
public class SyncPushService {
    public static final int MAX_ITEMS = 200;
    private static final String GONE_CODE = "HABIT_REMOVED";

    private final TransactionTemplate transaction;
    private final PlanLimitService planLimitService;
    private final HabitService habitService;
    private final HabitLogService logService;
    private final HabitRepository habitRepository;
    private final HabitLogRepository logRepository;
    private final SyncTombstoneRepository tombstones;
    private final Validator validator;

    public SyncPushService(PlatformTransactionManager transactionManager, PlanLimitService planLimitService,
            HabitService habitService, HabitLogService logService, HabitRepository habitRepository,
            HabitLogRepository logRepository, SyncTombstoneRepository tombstones, Validator validator) {
        this.transaction = new TransactionTemplate(transactionManager);
        this.planLimitService = planLimitService;
        this.habitService = habitService;
        this.logService = logService;
        this.habitRepository = habitRepository;
        this.logRepository = logRepository;
        this.tombstones = tombstones;
        this.validator = validator;
    }

    public List<ItemResult> push(UUID accountId, List<Item> items) {
        if (items.size() > MAX_ITEMS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SYNC_BATCH_TOO_LARGE",
                    "O envio aceita no máximo " + MAX_ITEMS + " itens por vez.");
        }
        List<ItemResult> results = new ArrayList<>(items.size());
        for (Item item : items) {
            results.add(processItem(accountId, item));
        }
        return results;
    }

    private ItemResult processItem(UUID accountId, Item item) {
        try {
            return transaction.execute(status -> {
                planLimitService.lockPlanForLimitCheck(accountId);
                return item.type() == EntityType.HABIT ? applyHabit(accountId, item) : applyLog(accountId, item);
            });
        } catch (ApiException exception) {
            if (exception.getStatus().value() == HttpStatus.UNAUTHORIZED.value()) throw exception;
            return new ItemResult(item.id(), item.type(), Outcome.REFUSED, null, null, exception.getCode(),
                    exception.getProperties().get("limit"), null, null);
        }
    }

    private ItemResult applyHabit(UUID accountId, Item item) {
        UUID id = item.id();
        boolean upsert = item.op() == Operation.UPSERT;
        Long base = item.baseVersion();
        Habit existing = habitRepository.findByIdAndAccountId(id, accountId).orElse(null);
        var tombstone = tombstones.find(accountId, SyncTombstoneRepository.HABIT, id).orElse(null);

        if (existing != null && existing.isHidden()) return gone(item, SyncTombstoneRepository.HIDDEN);
        if (existing == null && tombstone != null) {
            if (SyncTombstoneRepository.HIDDEN.equals(tombstone.reason())) {
                return gone(item, SyncTombstoneRepository.HIDDEN);
            }
            // Deleting what is already deleted is success (a retry after a lost answer).
            if (!upsert) return applied(item, tombstone.version(), tombstone.changeSeq());
            if (base != null) return gone(item, SyncTombstoneRepository.DELETED);
        }
        if (!upsert) {
            if (existing == null) return applied(item, null, null);
            if (base != null && base != existing.getVersion()) return conflict(item, currentHabit(existing));
            habitService.delete(accountId, id);
            var removed = tombstones.find(accountId, SyncTombstoneRepository.HABIT, id).orElseThrow();
            return applied(item, removed.version(), removed.changeSeq());
        }

        HabitFields fields = requireFields(item.habit());
        HabitService.HabitData data = habitData(id, fields, null);
        validate(new HabitController.HabitRequest(id, fields.name(), fields.description(), fields.category(),
                fields.unit(), fields.goal(), fields.frequency(), fields.daysOfWeek(), fields.context(),
                fields.preferredTime(), fields.startDate(), null));
        boolean archived = fields.archivedAt() != null;
        if (existing == null) {
            if (base != null) return gone(item, SyncTombstoneRepository.DELETED);
            Habit created = habitService.create(accountId, data, fields.archivedAt());
            return applied(item, created.getVersion(), created.getChangeSeq());
        }
        if (habitService.hasSameContent(existing, data, archived)) {
            return applied(item, existing.getVersion(), existing.getChangeSeq());
        }
        if (base == null || base != existing.getVersion()) return conflict(item, currentHabit(existing));
        Habit updated = habitService.update(accountId, id, habitData(id, fields, base), archived,
                fields.archivedAt());
        return applied(item, updated.getVersion(), updated.getChangeSeq());
    }

    private ItemResult applyLog(UUID accountId, Item item) {
        UUID id = item.id();
        Long base = item.baseVersion();
        HabitLog existing = logRepository.findByIdAndAccountId(id, accountId).orElse(null);

        if (item.op() == Operation.DELETE) {
            if (existing == null) {
                return tombstones.find(accountId, SyncTombstoneRepository.HABIT_LOG, id)
                        .map(tombstone -> applied(item, tombstone.version(), tombstone.changeSeq()))
                        .orElseGet(() -> applied(item, null, null));
            }
            Habit habit = existing.getHabit();
            if (habit.isHidden()) return gone(item, SyncTombstoneRepository.HIDDEN);
            if (base != null && base != existing.getVersion()) return conflict(item, currentLog(existing));
            logService.delete(accountId, habit.getId(), id);
            var removed = tombstones.find(accountId, SyncTombstoneRepository.HABIT_LOG, id).orElseThrow();
            return applied(item, removed.version(), removed.changeSeq());
        }

        LogFields fields = item.log();
        if (fields == null || fields.habitId() == null) throw validationFailed();
        Habit habit = habitRepository.findByIdAndAccountId(fields.habitId(), accountId).orElse(null);
        if (habit == null) {
            String reason = tombstones.find(accountId, SyncTombstoneRepository.HABIT, fields.habitId())
                    .map(SyncTombstoneRepository.Tombstone::reason).orElse(SyncTombstoneRepository.DELETED);
            return gone(item, reason);
        }
        if (habit.isHidden()) return gone(item, SyncTombstoneRepository.HIDDEN);
        validate(new HabitLogController.LogRequest(fields.date(), fields.timezone(), fields.status(),
                fields.quantity(), fields.durationMinutes(), fields.observation(), fields.source(),
                fields.occurredAt(), fields.declaredAt(), null));
        HabitLogService.LogData data = logData(fields, null);

        if (existing == null) {
            if (base != null) {
                String reason = tombstones.find(accountId, SyncTombstoneRepository.HABIT_LOG, id)
                        .map(SyncTombstoneRepository.Tombstone::reason).orElse(SyncTombstoneRepository.DELETED);
                return gone(item, reason);
            }
            HabitLog created = logService.upsert(accountId, habit.getId(), id, data).log();
            return applied(item, created.getVersion(), created.getChangeSeq());
        }
        if (!existing.getHabit().getId().equals(habit.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "HABIT_LOG_ID_ALREADY_EXISTS",
                    "O identificador do registro já está em uso.");
        }
        if (logService.hasSameContent(existing, data)) {
            return applied(item, existing.getVersion(), existing.getChangeSeq());
        }
        if (base == null || base != existing.getVersion()) return conflict(item, currentLog(existing));
        HabitLog updated = logService.upsert(accountId, habit.getId(), id, logData(fields, base)).log();
        return applied(item, updated.getVersion(), updated.getChangeSeq());
    }

    private HabitFields requireFields(HabitFields fields) {
        if (fields == null) throw validationFailed();
        return fields;
    }

    private void validate(Object request) {
        if (!validator.validate(request).isEmpty()) throw validationFailed();
    }

    private ApiException validationFailed() {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Os dados informados são inválidos.");
    }

    private HabitService.HabitData habitData(UUID id, HabitFields fields, Long version) {
        return new HabitService.HabitData(id, fields.name(), fields.description(), fields.category(), fields.unit(),
                fields.goal(), fields.frequency(), fields.daysOfWeek(), fields.context(), fields.preferredTime(),
                fields.startDate(), version);
    }

    private HabitLogService.LogData logData(LogFields fields, Long version) {
        HabitLogSource source = fields.source();
        return new HabitLogService.LogData(fields.date(), fields.timezone(), fields.status(), fields.quantity(),
                fields.durationMinutes(), fields.observation(), source, fields.occurredAt(), fields.declaredAt(),
                version);
    }

    private SyncChange currentHabit(Habit habit) {
        return SyncChange.ofHabit(HabitController.toResponse(habit), habit.getChangeSeq());
    }

    private SyncChange currentLog(HabitLog log) {
        return SyncChange.ofLog(HabitLogController.toResponse(log), log.getChangeSeq());
    }

    private ItemResult applied(Item item, Long version, Long changeSeq) {
        return new ItemResult(item.id(), item.type(), Outcome.APPLIED, version, changeSeq, null, null, null, null);
    }

    private ItemResult conflict(Item item, SyncChange current) {
        return new ItemResult(item.id(), item.type(), Outcome.CONFLICT, null, null, "VERSION_CONFLICT", null, null,
                current);
    }

    private ItemResult gone(Item item, String reason) {
        return new ItemResult(item.id(), item.type(), Outcome.GONE, null, null, GONE_CODE, null, reason, null);
    }
}
