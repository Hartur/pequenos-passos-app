package app.pequenos.passos.api.habitlog;

import java.util.UUID;

public record HabitDailyLogCount(UUID habitId, Long count) { }
