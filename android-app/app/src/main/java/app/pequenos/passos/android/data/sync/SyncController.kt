package app.pequenos.passos.android.data.sync

import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.data.db.ModeScope
import app.pequenos.passos.android.data.remote.SyncApi
import app.pequenos.passos.android.data.repository.HabitChangeListener
import app.pequenos.passos.android.data.session.SessionState
import app.pequenos.passos.android.data.session.SessionStore
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Ponto único da sincronização: roda o [SyncEngine] no banco ativo (um de cada vez), agenda os gatilhos
 * e expõe o [status]. Só age no modo conta e com sessão.
 */
class SyncController(
    private val scopes: StateFlow<ModeScope>,
    private val session: SessionStore,
    private val api: SyncApi,
    private val scheduler: SyncScheduler,
    private val clock: Clock,
    private val changes: HabitChangeListener = HabitChangeListener.None,
) {
    private val mutex = Mutex()
    private val unavailable = MutableStateFlow(false)

    /** Sincroniza agora (também usado pelo trabalho em segundo plano e por "Sincronizar agora"). */
    suspend fun syncNow(): SyncOutcome {
        val scope = scopes.value
        if (scope.key !is DataScopeKey.Account) return SyncOutcome.NoAccount
        when (session.state.value) {
            SessionState.Expired -> return SyncOutcome.SessionExpired
            SessionState.SignedOut -> return SyncOutcome.NoAccount
            SessionState.SignedIn -> Unit
        }
        return mutex.withLock {
            // Esperou a vez: a conta pode ter saído nesse meio tempo (o banco dela estaria fechado ou apagado).
            if (scopes.value !== scope || session.state.value != SessionState.SignedIn) return@withLock SyncOutcome.NoAccount
            SyncEngine(scope.database, api, clock, changes).run().also { unavailable.value = it is SyncOutcome.Unavailable }
        }
    }

    /** Roda [block] sem sincronização em andamento (sair da conta apaga o banco que o motor usaria). */
    suspend fun whileIdle(block: suspend () -> Unit) = mutex.withLock { block() }

    /** Depois de cada gravação local no modo conta: agenda o envio com pequena espera, sem bloquear a gravação. */
    fun onLocalWrite() = scheduler.requestSync(debounced = true)

    /** Ao abrir o aplicativo ou entrar na conta. */
    fun onAppOpen() {
        scheduler.ensurePeriodic()
        scheduler.requestSync(debounced = false)
    }

    /** Ao sair da conta. */
    fun onSignedOut() = scheduler.cancelAll()

    @OptIn(ExperimentalCoroutinesApi::class)
    val status: Flow<SyncStatus> = scopes.flatMapLatest { scope ->
        if (scope.key !is DataScopeKey.Account) {
            flowOf(SyncStatus.NoAccount)
        } else {
            val db = scope.database
            combine(
                session.state, db.habitDao().observePendingCount(), db.habitLogDao().observePendingCount(),
                db.syncMetaDao().observe(), unavailable,
            ) { state, habits, logs, meta, down ->
                when {
                    state == SessionState.SignedOut -> SyncStatus.NoAccount
                    state == SessionState.Expired -> SyncStatus.SessionExpired
                    down -> SyncStatus.Unavailable
                    habits + logs > 0 -> SyncStatus.Pending(habits + logs)
                    else -> SyncStatus.Synced(meta?.lastSyncAt)
                }
            }
        }
    }
}
