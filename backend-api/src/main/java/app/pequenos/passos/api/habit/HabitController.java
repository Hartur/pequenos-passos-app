package app.pequenos.passos.api.habit;

import app.pequenos.passos.api.domain.habit.HabitFrequency;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@Validated
@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/habits")
public class HabitController {
    private final HabitService habitService;

    public HabitController(HabitService habitService) {
        this.habitService = habitService;
    }

    @GetMapping
    public List<HabitResponse> list(@AuthenticationPrincipal UUID accountId) {
        return habitService.list(accountId).stream().map(HabitController::toResponse).toList();
    }

    @GetMapping("/{habitId}")
    public HabitResponse get(@AuthenticationPrincipal UUID accountId, @PathVariable UUID habitId) {
        return toResponse(habitService.get(accountId, habitId));
    }

    @PostMapping
    public ResponseEntity<HabitResponse> create(@AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody HabitRequest request) {
        Habit created = habitService.create(accountId, request.toData());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(created));
    }

    @PutMapping("/{habitId}")
    public HabitResponse update(@AuthenticationPrincipal UUID accountId, @PathVariable UUID habitId,
            @Valid @RequestBody HabitRequest request) {
        return toResponse(habitService.update(accountId, habitId, request.toData()));
    }

    @PostMapping("/{habitId}/archive")
    public HabitResponse archive(@AuthenticationPrincipal UUID accountId, @PathVariable UUID habitId) {
        return toResponse(habitService.archive(accountId, habitId));
    }

    @PostMapping("/{habitId}/unarchive")
    public HabitResponse unarchive(@AuthenticationPrincipal UUID accountId, @PathVariable UUID habitId) {
        return toResponse(habitService.unarchive(accountId, habitId));
    }

    @DeleteMapping("/{habitId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UUID accountId, @PathVariable UUID habitId) {
        habitService.delete(accountId, habitId);
        return ResponseEntity.noContent().build();
    }

    private static HabitResponse toResponse(Habit habit) {
        List<Integer> daysOfWeek = new ArrayList<>();
        for (int day = 1; day <= 7; day++) {
            if ((habit.getDaysOfWeekMask() & (1 << (day - 1))) != 0) daysOfWeek.add(day);
        }
        return new HabitResponse(habit.getId(), habit.getName(), habit.getDescription(), habit.getCategory(),
                habit.getUnit(), habit.getGoal(), habit.getFrequency(), daysOfWeek, habit.getContext(),
                habit.getPreferredTime(), habit.getStartDate(), habit.getArchivedAt(), habit.getCreatedAt(),
                habit.getUpdatedAt(), habit.getVersion());
    }

    public record HabitRequest(UUID id, @NotBlank @Size(max = 80) String name,
            @Size(max = 500) String description, @Size(max = 40) String category, @Size(max = 40) String unit,
            @DecimalMin(value = "0.001") @Digits(integer = 9, fraction = 3) BigDecimal goal,
            HabitFrequency frequency, @Size(max = 7) List<Integer> daysOfWeek, @Size(max = 500) String context,
            LocalTime preferredTime, LocalDate startDate, Long version) {
        HabitService.HabitData toData() {
            return new HabitService.HabitData(id, name, description, category, unit, goal, frequency,
                    daysOfWeek, context, preferredTime, startDate, version);
        }
    }

    public record HabitResponse(UUID id, String name, String description, String category, String unit,
            BigDecimal goal, HabitFrequency frequency, List<Integer> daysOfWeek, String context,
            LocalTime preferredTime, LocalDate startDate, Instant archivedAt, Instant createdAt, Instant updatedAt,
            long version) { }
}
