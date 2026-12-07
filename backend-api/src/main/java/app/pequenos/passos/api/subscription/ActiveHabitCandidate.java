package app.pequenos.passos.api.subscription;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ActiveHabitCandidate(UUID id, String name, String category,
        LocalDate lastLogDate, Instant removalScheduledAt) { }
