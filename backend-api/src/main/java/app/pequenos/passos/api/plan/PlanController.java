package app.pequenos.passos.api.plan;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.domain.plan.PlanLimits;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.habitlog.HabitLogRepository;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/me/plan")
public class PlanController {
    private final UserAccountRepository accountRepository;
    private final HabitRepository habitRepository;
    private final HabitLogRepository habitLogRepository;

    public PlanController(UserAccountRepository accountRepository, HabitRepository habitRepository,
            HabitLogRepository habitLogRepository) {
        this.accountRepository = accountRepository;
        this.habitRepository = habitRepository;
        this.habitLogRepository = habitLogRepository;
    }

    @GetMapping
    public PlanResponse getPlan(@AuthenticationPrincipal UUID accountId) {
        var account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "INVALID_CREDENTIALS", "As credenciais informadas são inválidas."));
        AccountPlan plan = account.getPlan();
        long activeHabitCount = habitRepository.countByAccountIdAndArchivedAtIsNull(accountId);
        long dailyLogCount = habitLogRepository.countByAccountIdAndRecordDate(
                accountId, java.time.LocalDate.now(ZoneId.of(account.getTimezone())));
        return new PlanResponse(plan, plan.limits(), new Usage(activeHabitCount, dailyLogCount));
    }

    public record PlanResponse(AccountPlan plan, PlanLimits limits, Usage usage) { }
    public record Usage(Long activeHabits, Long dailyLogs) { }
}
