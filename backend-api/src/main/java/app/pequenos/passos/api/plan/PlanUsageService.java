package app.pequenos.passos.api.plan;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.habitlog.HabitLogRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reports an account's plan and how much of its limits is in use today, in the account's timezone. */
@Service
public class PlanUsageService {
    private final UserAccountRepository accountRepository;
    private final HabitRepository habitRepository;
    private final HabitLogRepository habitLogRepository;

    public PlanUsageService(UserAccountRepository accountRepository, HabitRepository habitRepository,
            HabitLogRepository habitLogRepository) {
        this.accountRepository = accountRepository;
        this.habitRepository = habitRepository;
        this.habitLogRepository = habitLogRepository;
    }

    @Transactional(readOnly = true)
    public PlanUsage getUsage(UUID accountId) {
        UserAccount account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "INVALID_CREDENTIALS", "As credenciais informadas são inválidas."));
        long activeHabits = habitRepository.countByAccountIdAndArchivedAtIsNull(accountId);
        LocalDate today = LocalDate.now(ZoneId.of(account.getTimezone()));
        long dailyLogs = habitLogRepository.countByAccountIdAndRecordDate(accountId, today);
        List<HabitLogs> dailyLogsByHabit = habitLogRepository
                .countPerHabitByAccountIdAndRecordDate(accountId, today).stream()
                .map(entry -> new HabitLogs(entry.habitId(), entry.count()))
                .toList();
        return new PlanUsage(account.getPlan(), activeHabits, dailyLogs, dailyLogsByHabit);
    }

    public record PlanUsage(AccountPlan plan, long activeHabits, long dailyLogs, List<HabitLogs> dailyLogsByHabit) { }

    public record HabitLogs(UUID habitId, long count) { }
}
