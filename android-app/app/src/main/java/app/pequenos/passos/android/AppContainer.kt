package app.pequenos.passos.android

import android.content.Context
import androidx.room.Room
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.remote.ApiClient
import app.pequenos.passos.android.data.remote.AccountApi
import app.pequenos.passos.android.data.remote.AuthApi
import app.pequenos.passos.android.ui.auth.AccessGateway
import app.pequenos.passos.android.ui.auth.ApiAccessGateway
import app.pequenos.passos.android.data.session.KeystoreTokenCipher
import app.pequenos.passos.android.data.session.AccountExit
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.data.db.ModeHolder
import app.pequenos.passos.android.data.db.ModeScope
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.PlanLimitsProvider
import app.pequenos.passos.android.reminders.ReminderHabits
import java.util.UUID
import kotlinx.coroutines.launch
import app.pequenos.passos.android.reminders.AndroidReminderAlarms
import app.pequenos.passos.android.reminders.AndroidReminderNotifier
import app.pequenos.passos.android.reminders.QuickActionHandler
import app.pequenos.passos.android.reminders.ReminderScheduler
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import app.pequenos.passos.android.data.remote.SyncApi
import app.pequenos.passos.android.ui.subscription.AppPlanGateway
import app.pequenos.passos.android.data.remote.SubscriptionApi
import app.pequenos.passos.android.data.remote.DataRequestApi
import app.pequenos.passos.android.data.privacy.FileDataRequestStore
import app.pequenos.passos.android.ui.mydata.AppDataRequestGateway
import app.pequenos.passos.android.ui.mydata.DataRequestGateway
import app.pequenos.passos.android.data.db.AccountPlanState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import app.pequenos.passos.android.data.session.SessionState
import app.pequenos.passos.android.data.sync.SyncController
import app.pequenos.passos.android.data.sync.SyncScheduler
import app.pequenos.passos.android.data.sync.WorkManagerSyncScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import app.pequenos.passos.android.data.migration.AppMigrationGateway
import kotlinx.coroutines.flow.distinctUntilChanged
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Container de injeção de dependências manual (sem Hilt).
 * Há um banco por modo (sem conta e por conta); repositórios e lembretes seguem o banco ativo ([modeHolder]).
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Trabalho que deve terminar mesmo sem tela (receptores de lembretes). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Plano do banco ativo: fixo sem conta; com conta, a cópia do `account` de `/sync/changes`, que muda ao assinar,
     * cancelar ou escolher o hábito. As telas leem os limites daqui.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val planState: StateFlow<AccountPlanState> by lazy {
        val noAccount = AccountPlanState(limits = PlanLimits.FREE_NO_ACCOUNT)
        modeHolder.scope.flatMapLatest { scope ->
            if (scope.key is DataScopeKey.Account) scope.database.syncMetaDao().observe().map { AccountPlanState.of(it) } else flowOf(noAccount)
        }.stateIn(appScope, SharingStarted.Eagerly, noAccount)
    }

    val planLimits: StateFlow<PlanLimits> by lazy {
        planState.map { it.limits }.stateIn(appScope, SharingStarted.Eagerly, PlanLimits.FREE_NO_ACCOUNT)
    }

    val activeHabitLimit: StateFlow<Int> by lazy {
        planLimits.map { it.activeHabits }.stateIn(appScope, SharingStarted.Eagerly, PlanLimits.FREE_NO_ACCOUNT.activeHabits)
    }

    /** Lido do banco (não do fluxo, que começa vazio): a ação da notificação pode ser a primeira coisa a rodar no processo. */
    private suspend fun choicePending(): Boolean {
        val scope = modeHolder.current
        return scope.key is DataScopeKey.Account && scope.database.syncMetaDao().get()?.activeHabitChoicePending == true
    }

    /** Sessão da conta: tokens cifrados com o Keystore, fora do banco (que é por modo). */
    val sessionStore: SessionStore by lazy {
        SessionStore(File(appContext.noBackupFilesDir, "session.bin"), KeystoreTokenCipher())
    }

    /** Banco ativo: o do modo sem conta ou o da conta da sessão. Repositórios e telas seguem [ModeHolder.scope]. */
    val modeHolder: ModeHolder by lazy {
        ModeHolder(::openScope, DataScopeKey.of(sessionStore.accountId.value)) { previousIds ->
            reminderScheduler.reschedule(previousIds)
        }
    }

    private fun openScope(key: DataScopeKey): ModeScope {
        val builder = Room.databaseBuilder(appContext, AppDatabase::class.java, key.databaseName)
        if (BuildConfig.DEBUG) builder.fallbackToDestructiveMigration(dropAllTables = true)
        val database = builder.build()
        val account = key is DataScopeKey.Account
        val limits: PlanLimitsProvider = if (account) AccountPlanLimits(database.syncMetaDao()) else PlanLimits.FREE_NO_ACCOUNT
        return ModeScope(
            key = key,
            database = database,
            habitRepository = HabitRepository(database, limits, changes = reminderScheduler, accountMode = account, onLocalWrite = ::requestSyncAfterWrite),
            habitLogRepository = HabitLogRepository(database, limits, accountMode = account, onLocalWrite = ::requestSyncAfterWrite),
            recordsRepository = RecordsRepository(database),
            preferencesRepository = PreferencesRepository(database),
        )
    }

    private fun requestSyncAfterWrite() = syncController.onLocalWrite()

    /**
     * Segue a conta da sessão: ao entrar ou sair, passa ao banco do outro modo e reagenda os lembretes. Com conta,
     * sincroniza ao abrir e ao entrar de novo; sem conta, cancela o trabalho em segundo plano.
     */
    fun startModeTracking() {
        appScope.launch {
            sessionStore.accountId.collect { modeHolder.switchTo(DataScopeKey.of(it)) }
        }
        appScope.launch {
            combine(sessionStore.accountId, sessionStore.state) { account, state -> account != null && state == SessionState.SignedIn }
                .distinctUntilChanged()
                .collect { signedIn -> if (signedIn) syncController.onAppOpen() else syncController.onSignedOut() }
        }
    }

    val database: AppDatabase get() = modeHolder.current.database

    private val activeReminderHabits = object : ReminderHabits {
        override suspend fun find(id: UUID) = modeHolder.current.reminderHabits.find(id)
        override suspend fun all() = modeHolder.current.reminderHabits.all()
    }

    val reminderNotifier: AndroidReminderNotifier by lazy { AndroidReminderNotifier(appContext) }
    private val openDetailsAfterAction: suspend () -> Boolean = { preferencesRepository.observeOpenDetailsAfterNotification().first() }

    val reminderScheduler: ReminderScheduler by lazy {
        ReminderScheduler(activeReminderHabits, AndroidReminderAlarms(appContext), reminderNotifier, openDetailsAfterAction)
    }

    /** Sem estado: lê hábitos e registros do banco ativo no momento da chamada. */
    val quickActionHandler: QuickActionHandler
        get() = QuickActionHandler(activeReminderHabits, habitLogRepository, reminderNotifier, openDetailsAfterAction, ::choicePending)

    val habitRepository: HabitRepository get() = modeHolder.current.habitRepository
    val habitLogRepository: HabitLogRepository get() = modeHolder.current.habitLogRepository
    val recordsRepository: RecordsRepository get() = modeHolder.current.recordsRepository
    val preferencesRepository: PreferencesRepository get() = modeHolder.current.preferencesRepository

    val syncScheduler: SyncScheduler by lazy { WorkManagerSyncScheduler(appContext) }
    val syncApi: SyncApi by lazy { SyncApi(apiClient) }

    /** Sincronização do banco da conta ativa; também alimenta o estado mostrado em Mais. */
    val syncController: SyncController by lazy {
        SyncController(modeHolder.scope, sessionStore, syncApi, syncScheduler, DeviceClock, reminderScheduler)
    }

    val apiClient: ApiClient by lazy { ApiClient(BuildConfig.API_BASE_URL.toHttpUrl(), sessionStore) }
    val authApi: AuthApi by lazy { AuthApi(apiClient, sessionStore) }
    val accountApi: AccountApi by lazy { AccountApi(apiClient) }
    val subscriptionApi: SubscriptionApi by lazy { SubscriptionApi(apiClient) }
    val dataRequestApi: DataRequestApi by lazy { DataRequestApi(apiClient) }

    /** Solicitação de dados da conta ligada neste aparelho (a última fica guardada, pois a API não lista as anteriores). */
    fun dataRequestGateway(): DataRequestGateway? {
        val accountId = sessionStore.accountId.value ?: return null
        return AppDataRequestGateway(dataRequestApi, FileDataRequestStore.forAccount(appContext.noBackupFilesDir, accountId))
    }

    val accessGateway: AccessGateway by lazy { ApiAccessGateway(authApi, accountApi, sessionStore, migrationGateway) { migrationPending.value = true } }

    /** Assinatura e escolha do hábito sobre o banco da conta de [scope]. */
    fun planGateway(scope: ModeScope) =
        AppPlanGateway(
            subscriptionApi, scope.database.syncMetaDao(),
            combine(scope.database.habitDao().observeUnsyncedCount(), scope.database.habitLogDao().observeUnsyncedCount()) { h, l -> h + l },
            syncController::syncNow,
        ) { accountExit.signOut() }

    /** Sair da conta e excluir a conta: sessão, banco da conta, trabalho em segundo plano e lembretes. */
    val accountExit: AccountExit by lazy {
        AccountExit(
            modeHolder, sessionStore,
            revokeSession = { authApi.logout() },
            deleteRemote = accountApi::deleteAccount,
            cancelSync = syncController::onSignedOut,
            whileSyncIdle = syncController::whileIdle,
            deleteDatabase = {
                appContext.deleteDatabase(it.databaseName)
                (it as? DataScopeKey.Account)?.let { account -> FileDataRequestStore.forAccount(appContext.noBackupFilesDir, account.accountId).clear() }
            },
        )
    }

    /** Há uma migração do modo sem conta a oferecer (depois de entrar); a tela bloqueia o restante até terminar. */
    val migrationPending = MutableStateFlow(false)

    val migrationGateway: AppMigrationGateway by lazy {
        AppMigrationGateway(modeHolder, syncController::syncNow, syncController::onAppOpen, DeviceClock, reminderScheduler)
    }
}
