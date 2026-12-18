package app.pequenos.passos.android

import android.content.Context
import androidx.room.Room
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.domain.model.PlanLimits

/**
 * Container de injeção de dependências manual (sem Hilt).
 * Sem conta, vale o plano gratuito local; o modo com conta trocará os limites e acrescentará a sincronização.
 */
class AppContainer(context: Context) {
    private val planLimits = PlanLimits.FREE_NO_ACCOUNT

    val database: AppDatabase by lazy {
        Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, AppDatabase.NAME).build()
    }

    val habitRepository: HabitRepository by lazy { HabitRepository(database, planLimits) }
    val habitLogRepository: HabitLogRepository by lazy { HabitLogRepository(database, planLimits) }
    val recordsRepository: RecordsRepository by lazy { RecordsRepository(database) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(database) }
}
