package app.pequenos.passos.api.report;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@Validated
@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/reports")
public class DailyReportController {
    private final DailyReportService reportService;

    public DailyReportController(DailyReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/daily")
    @Operation(summary = "Consultar relatório diário",
            description = "Retorna hábitos visíveis e o estado de cada dia no período. Em dias sem registro, o status é NO_RECORD. No Premium, todos os statuses do dia são retornados em ordem de declaração, sem agregação.")
    public DailyReportService.DailyReport getDailyReport(@AuthenticationPrincipal UUID accountId,
            @RequestParam @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.getReport(accountId, from, to);
    }
}
