package app.pequenos.passos.api.habitlog;

import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@Validated
@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/habits/{habitId}/logs")
public class HabitLogController {
    private final HabitLogService logService;

    public HabitLogController(HabitLogService logService) {
        this.logService = logService;
    }

    @GetMapping
    public List<LogResponse> list(@AuthenticationPrincipal UUID accountId, @PathVariable UUID habitId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return logService.list(accountId, habitId, from, to).stream().map(HabitLogController::toResponse).toList();
    }

    @PutMapping("/{logId}")
    public ResponseEntity<LogResponse> upsert(@AuthenticationPrincipal UUID accountId,
            @PathVariable UUID habitId, @PathVariable UUID logId, @Valid @RequestBody LogRequest request) {
        HabitLogService.UpsertResult result = logService.upsert(accountId, habitId, logId, request.toData());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(toResponse(result.log()));
    }

    @DeleteMapping("/{logId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UUID accountId,
            @PathVariable UUID habitId, @PathVariable UUID logId) {
        logService.delete(accountId, habitId, logId);
        return ResponseEntity.noContent().build();
    }

    private static LogResponse toResponse(HabitLog log) {
        return new LogResponse(log.getId(), log.getHabit().getId(), log.getRecordDate(), log.getStatus(),
                log.getQuantity(), log.getDurationMinutes(), log.getObservation(), log.getSource(),
                log.getDeclaredAt(), log.getOccurredAt(), log.getCreatedAt(), log.getUpdatedAt(), log.getVersion());
    }

    public record LogRequest(@NotNull LocalDate date, @Size(max = 64) String timezone,
            @NotNull HabitLogStatus status, @DecimalMin("0") @Digits(integer = 9, fraction = 3) BigDecimal quantity,
            @Min(0) @Max(1440) Integer durationMinutes, @Size(max = 1000) String observation,
            HabitLogSource source, Instant occurredAt, Instant declaredAt, Long version) {
        HabitLogService.LogData toData() {
            return new HabitLogService.LogData(date, timezone, status, quantity, durationMinutes,
                    observation, source, occurredAt, declaredAt, version);
        }
    }

    public record LogResponse(UUID id, UUID habitId, LocalDate date, HabitLogStatus status,
            BigDecimal quantity, Integer durationMinutes, String observation, HabitLogSource source,
            Instant declaredAt, Instant occurredAt, Instant createdAt, Instant updatedAt, long version) { }
}
