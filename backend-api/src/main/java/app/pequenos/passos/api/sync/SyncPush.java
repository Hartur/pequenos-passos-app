package app.pequenos.passos.api.sync;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import app.pequenos.passos.api.domain.habit.HabitFrequency;
import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;

/** Request and response shapes of {@code POST /sync/changes}. */
public final class SyncPush {
    private SyncPush() { }

    public enum EntityType { HABIT, HABIT_LOG }

    public enum Operation { UPSERT, DELETE }

    public enum Outcome { APPLIED, CONFLICT, REFUSED, GONE }

    /** The 1..200 size rule is checked by the service so the oversize case has its own error code. */
    public record Request(@NotNull @Size(min = 1) List<@NotNull @Valid Item> items) { }

    public record Item(@NotNull EntityType type, @NotNull Operation op, @NotNull UUID id, Long baseVersion,
            HabitFields habit, LogFields log) { }

    /** Habit fields as the web resource has them, plus {@code archivedAt}. Field rules are checked per item. */
    public record HabitFields(String name, String description, String category, String unit, BigDecimal goal,
            HabitFrequency frequency, List<Integer> daysOfWeek, String context, LocalTime preferredTime,
            LocalDate startDate, Instant archivedAt) { }

    /** Log fields as the web resource has them, plus the habit. Field rules are checked per item. */
    public record LogFields(UUID habitId, LocalDate date, String timezone, HabitLogStatus status, BigDecimal quantity,
            Integer durationMinutes, String observation, HabitLogSource source, Instant declaredAt,
            Instant occurredAt) { }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ItemResult(UUID id, EntityType type, Outcome outcome, Long version, Long changeSeq, String code,
            Object limit, String reason, SyncChange current) { }

    public record Response(List<ItemResult> results) { }
}
