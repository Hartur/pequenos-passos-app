package app.pequenos.passos.android.data.db

import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.reminders.ReminderHabits
import app.pequenos.passos.android.reminders.RoomReminderHabits
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Banco de um modo e tudo o que depende dele. A interface refaz seus ViewModels quando [key] muda. */
class ModeScope(
    val key: DataScopeKey,
    val database: AppDatabase,
    val habitRepository: HabitRepository,
    val habitLogRepository: HabitLogRepository,
    val recordsRepository: RecordsRepository,
    val preferencesRepository: PreferencesRepository,
) {
    val reminderHabits: ReminderHabits = RoomReminderHabits(database.habitDao())
}

/**
 * Guarda o escopo ativo (banco do modo sem conta ou da conta) e troca quando a sessão muda. Cada banco é aberto
 * uma vez e reaproveitado ao voltar para o modo (duas instâncias do mesmo arquivo não se avisariam das mudanças).
 * [onSwitched] recebe os identificadores de hábito do escopo anterior, para cancelar lembretes que não valem mais.
 */
class ModeHolder(
    private val factory: (DataScopeKey) -> ModeScope,
    initial: DataScopeKey,
    private val onSwitched: suspend (previousHabitIds: List<UUID>) -> Unit = {},
) {
    private val opened = mutableMapOf<DataScopeKey, ModeScope>()
    private val mutex = Mutex()
    private val _scope = MutableStateFlow(open(initial))

    val scope: StateFlow<ModeScope> = _scope

    val current: ModeScope get() = _scope.value

    /** Passa a usar o banco de [key]. Sem efeito se já é o ativo. */
    suspend fun switchTo(key: DataScopeKey) = mutex.withLock {
        val previous = _scope.value
        if (previous.key == key) return@withLock
        val previousIds = previous.reminderHabits.all().map { it.id }
        _scope.value = open(key)
        onSwitched(previousIds)
    }

    /** Escopo de [key] sem torná-lo o ativo (a migração lê o banco sem conta enquanto a conta já está ativa). */
    suspend fun scopeFor(key: DataScopeKey): ModeScope = mutex.withLock { open(key) }

    /** Fecha o banco de [key] (que não pode ser o ativo), para que o arquivo possa ser apagado ao sair da conta. */
    suspend fun close(key: DataScopeKey) = mutex.withLock {
        check(_scope.value.key != key) { "O banco ativo não pode ser fechado" }
        opened.remove(key)?.database?.close()
    }

    private fun open(key: DataScopeKey): ModeScope = opened.getOrPut(key) { factory(key) }
}
