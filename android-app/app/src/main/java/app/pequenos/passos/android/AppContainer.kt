package app.pequenos.passos.android

import android.content.Context
import androidx.room.Room
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.remote.ApiClient
import app.pequenos.passos.android.data.remote.AuthApi
import app.pequenos.passos.android.data.session.KeystoreTokenCipher
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.reminders.AndroidReminderAlarms
import app.pequenos.passos.android.reminders.AndroidReminderNotifier
import app.pequenos.passos.android.reminders.QuickActionHandler
import app.pequenos.passos.android.reminders.ReminderScheduler
import app.pequenos.passos.android.reminders.RoomReminderHabits
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Container de injeção de dependências manual (sem Hilt).
 * Sem conta, vale o plano gratuito local; o modo com conta trocará os limites e acrescentará a sincronização.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Trabalho que deve terminar mesmo sem tela (receptores de lembretes). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val planLimits = PlanLimits.FREE_NO_ACCOUNT

    val database: AppDatabase by lazy {
        Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, AppDatabase.NAME).build()
    }

    private val reminderHabits by lazy { RoomReminderHabits(database.habitDao()) }
    val reminderNotifier: AndroidReminderNotifier by lazy { AndroidReminderNotifier(appContext) }
    private val openDetailsAfterAction: suspend () -> Boolean = { preferencesRepository.observeOpenDetailsAfterNotification().first() }

    val reminderScheduler: ReminderScheduler by lazy {
        ReminderScheduler(reminderHabits, AndroidReminderAlarms(appContext), reminderNotifier, openDetailsAfterAction)
    }
    val quickActionHandler: QuickActionHandler by lazy {
        QuickActionHandler(reminderHabits, habitLogRepository, reminderNotifier, openDetailsAfterAction)
    }

    val habitRepository: HabitRepository by lazy { HabitRepository(database, planLimits, changes = reminderScheduler) }
    val habitLogRepository: HabitLogRepository by lazy { HabitLogRepository(database, planLimits) }
    val recordsRepository: RecordsRepository by lazy { RecordsRepository(database) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(database) }

    /** Sessão da conta: tokens cifrados com o Keystore, fora do banco (que é por modo). */
    val sessionStore: SessionStore by lazy {
        SessionStore(File(appContext.noBackupFilesDir, "session.bin"), KeystoreTokenCipher())
    }
    val apiClient: ApiClient by lazy { ApiClient(BuildConfig.API_BASE_URL.toHttpUrl(), sessionStore) }
    val authApi: AuthApi by lazy { AuthApi(apiClient, sessionStore) }
}
