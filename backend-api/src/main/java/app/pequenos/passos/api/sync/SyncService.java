package app.pequenos.passos.api.sync;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.domain.plan.PlanLimits;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.Habit;
import app.pequenos.passos.api.habit.HabitController;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.habitlog.HabitLogController;
import app.pequenos.passos.api.habitlog.HabitLogRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Incremental read of an account's habits, logs and removal markers by change number. */
@Service
public class SyncService {
    private final JdbcTemplate jdbcTemplate;
    private final UserAccountRepository accountRepository;
    private final HabitRepository habitRepository;
    private final HabitLogRepository logRepository;
    private final SyncTombstoneRepository tombstones;

    public SyncService(JdbcTemplate jdbcTemplate, UserAccountRepository accountRepository,
            HabitRepository habitRepository, HabitLogRepository logRepository, SyncTombstoneRepository tombstones) {
        this.jdbcTemplate = jdbcTemplate;
        this.accountRepository = accountRepository;
        this.habitRepository = habitRepository;
        this.logRepository = logRepository;
        this.tombstones = tombstones;
    }

    /**
     * Reads one page. Everything runs in one {@code REPEATABLE READ} snapshot, so the three sources (habits, logs,
     * markers) are consistent with each other and with the account counter. Writers number their changes while
     * holding the account row lock, so every number up to the counter seen here is already visible: moving the
     * cursor to it can never skip a change that commits later.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page changes(UUID accountId, String cursorText, int limit) {
        long cursor = parseCursor(cursorText);
        // First statement of the transaction: it fixes the snapshot.
        long[] counters = jdbcTemplate.query(
                "SELECT change_seq, sync_purged_through_seq FROM app.user_account WHERE id = ?",
                (rs, row) -> new long[] {rs.getLong(1), rs.getLong(2)}, accountId).stream().findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                        "As credenciais informadas são inválidas."));
        AccountState account = accountState(accountId);
        if (cursorText != null && cursor < counters[1]) {
            return new Page(List.of(), null, false, true, account);
        }

        PageRequest window = PageRequest.of(0, limit + 1);
        List<SyncChange> merged = new ArrayList<>();
        habitRepository.findChangedVisible(accountId, cursor, window).forEach(habit ->
                merged.add(SyncChange.ofHabit(HabitController.toResponse(habit), habit.getChangeSeq())));
        logRepository.findChangedVisible(accountId, cursor, window).forEach(log ->
                merged.add(SyncChange.ofLog(HabitLogController.toResponse(log), log.getChangeSeq())));
        tombstones.findAfter(accountId, cursor, limit + 1).forEach(tombstone ->
                merged.add(SyncChange.ofRemoval(tombstone)));
        merged.sort(Comparator.comparingLong(SyncChange::changeSeq));

        boolean hasMore = merged.size() > limit;
        List<SyncChange> page = hasMore ? new ArrayList<>(merged.subList(0, limit)) : merged;
        // Without more pages, the whole range up to the counter was read (hidden rows consume numbers too).
        long next = hasMore ? page.get(page.size() - 1).changeSeq() : Math.max(cursor, counters[0]);
        return new Page(page, Long.toString(next), hasMore, false, account);
    }

    private AccountState accountState(UUID accountId) {
        UserAccount account = accountRepository.findById(accountId).orElseThrow();
        List<Habit> hidden = habitRepository.findByAccountIdAndHiddenAtIsNotNull(accountId);
        Instant removalAt = hidden.stream().map(Habit::getRemovalScheduledAt)
                .filter(value -> value != null).min(Instant::compareTo).orElse(null);
        AccountPlan plan = account.getPlan();
        return new AccountState(plan, plan.limits(), account.isActiveHabitChoicePending(), hidden.size(), removalAt);
    }

    private long parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) return 0;
        try {
            long value = Long.parseLong(cursor.trim());
            if (value >= 0) return value;
        } catch (NumberFormatException ignored) {
            // falls through to the error below
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURSOR", "O marcador de sincronização é inválido.");
    }

    public record AccountState(AccountPlan plan, PlanLimits limits, boolean activeHabitChoicePending,
            int hiddenHabitCount, Instant removalAt) { }

    public record Page(List<SyncChange> changes, String nextCursor, boolean hasMore, boolean resetRequired,
            AccountState account) { }
}
