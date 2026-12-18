package app.pequenos.passos.android.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Agenda a sincronização em segundo plano. Nunca bloqueia quem chama. */
interface SyncScheduler {
    /** Garante o trabalho periódico (a cada 6 h, com rede). */
    fun ensurePeriodic()

    /** Pede uma sincronização única; [debounced] espera alguns segundos para juntar gravações seguidas. */
    fun requestSync(debounced: Boolean)

    /** Cancela tudo (sair da conta). */
    fun cancelAll()
}

/**
 * WorkManager resolve rede, novas tentativas com espera crescente e sobrevivência ao processo.
 * Trabalho único `sync-now` com `KEEP`: gravações em sequência não empilham trabalhos, e o motor repete o envio
 * enquanto houver pendências novas.
 */
class WorkManagerSyncScheduler(private val context: Context) : SyncScheduler {
    private val workManager get() = WorkManager.getInstance(context)

    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    override fun ensurePeriodic() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(PERIOD_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    override fun requestSync(debounced: Boolean) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .apply { if (debounced) setInitialDelay(DEBOUNCE_SECONDS, TimeUnit.SECONDS) }
            .build()
        workManager.enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    override fun cancelAll() {
        workManager.cancelUniqueWork(PERIODIC)
        workManager.cancelUniqueWork(NOW)
    }

    companion object {
        const val PERIODIC = "sync-periodic"
        const val NOW = "sync-now"
        const val PERIOD_HOURS = 6L
        const val BACKOFF_SECONDS = 30L
        const val DEBOUNCE_SECONDS = 5L
    }
}

/** Quem expõe o [SyncController] ao [SyncWorker] (a aplicação). */
interface SyncControllerProvider {
    val syncController: SyncController
}

/** Executa uma rodada. Sem rede ou servidor fora do ar: tenta de novo com espera crescente; sessão expirada: não. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val controller = (applicationContext as? SyncControllerProvider)?.syncController ?: return Result.success()
        return when (controller.syncNow()) {
            is SyncOutcome.Unavailable -> Result.retry()
            else -> Result.success()
        }
    }
}
