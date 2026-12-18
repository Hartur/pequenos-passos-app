package app.pequenos.passos.android.reminders

import app.pequenos.passos.android.data.db.HabitDao
import app.pequenos.passos.android.data.db.toDomain
import app.pequenos.passos.android.domain.model.Habit
import java.util.UUID

class RoomReminderHabits(private val dao: HabitDao) : ReminderHabits {
    override suspend fun find(id: UUID): Habit? = dao.getById(id)?.toDomain()
    override suspend fun all(): List<Habit> = dao.getAll().map { it.toDomain() }
}
