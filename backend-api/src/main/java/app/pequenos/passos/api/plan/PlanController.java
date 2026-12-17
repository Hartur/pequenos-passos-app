package app.pequenos.passos.api.plan;

import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.domain.plan.PlanLimits;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/me/plan")
public class PlanController {
    private final PlanUsageService planUsageService;

    public PlanController(PlanUsageService planUsageService) {
        this.planUsageService = planUsageService;
    }

    @GetMapping
    public PlanResponse getPlan(@AuthenticationPrincipal UUID accountId) {
        PlanUsageService.PlanUsage usage = planUsageService.getUsage(accountId);
        AccountPlan plan = usage.plan();
        List<HabitDailyLogs> dailyLogsByHabit = usage.dailyLogsByHabit().stream()
                .map(entry -> new HabitDailyLogs(entry.habitId(), entry.count()))
                .toList();
        return new PlanResponse(plan, plan.limits(),
                new Usage(usage.activeHabits(), usage.dailyLogs(), dailyLogsByHabit));
    }

    public record PlanResponse(AccountPlan plan, PlanLimits limits, Usage usage) { }

    public record Usage(
            @Schema(description = "Hábitos ativos (não arquivados nem ocultados); comparável a limits.activeHabits.")
            Long activeHabits,
            @Schema(description = "Total de registros de hoje, no fuso horário da conta, somando todos os hábitos "
                    + "não ocultados (inclusive arquivados). Não é comparável a limits.dailyLogsPerHabit; "
                    + "use dailyLogsByHabit para isso.")
            Long dailyLogs,
            @Schema(description = "Registros de hoje por hábito, no fuso horário da conta, apenas para hábitos não "
                    + "ocultados com ao menos um registro hoje. Cada count é comparável a limits.dailyLogsPerHabit; "
                    + "a soma dos counts é igual a dailyLogs.")
            List<HabitDailyLogs> dailyLogsByHabit) { }

    public record HabitDailyLogs(UUID habitId, long count) { }
}
