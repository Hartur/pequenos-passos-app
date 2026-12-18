package app.pequenos.passos.android.data.migration

import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.data.db.ModeHolder
import app.pequenos.passos.android.data.repository.HabitChangeListener
import app.pequenos.passos.android.data.sync.SyncOutcome
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

sealed interface MigrationPreparation {
    data class Ready(val offer: MigrationOffer) : MigrationPreparation
    data object NothingToMigrate : MigrationPreparation

    /** Não foi possível ler a conta (sem rede, servidor fora do ar ou sessão expirada); os dados do aparelho seguem intactos. */
    data object Unavailable : MigrationPreparation
}

/** O que a tela de migração usa; separado do banco para ser testável. */
interface MigrationGateway {
    /** Faz a primeira leitura da conta e calcula o que há para levar. */
    suspend fun prepare(): MigrationPreparation

    suspend fun migrate(choice: ActiveChoice?): MigrationResult
}

/** Verificação rápida feita no login, antes de trocar de banco: há dados no aparelho sem conta? */
fun interface LocalDataProbe {
    suspend fun hasLocalData(): Boolean

    companion object {
        val None = LocalDataProbe { false }
    }
}

class AppMigrationGateway(
    private val modeHolder: ModeHolder,
    private val syncNow: suspend () -> SyncOutcome,
    private val afterMigration: () -> Unit,
    private val clock: Clock,
    private val changes: HabitChangeListener = HabitChangeListener.None,
) : MigrationGateway, LocalDataProbe {

    override suspend fun hasLocalData(): Boolean =
        modeHolder.scopeFor(DataScopeKey.NoAccount).database.habitDao().getAll().isNotEmpty()

    private suspend fun migrator(): LocalDataMigrator? {
        val account = withTimeoutOrNull(SWITCH_TIMEOUT_MS) { modeHolder.scope.first { it.key is DataScopeKey.Account } } ?: return null
        val local = modeHolder.scopeFor(DataScopeKey.NoAccount)
        return LocalDataMigrator(local.database, account.database, AccountPlanLimits(account.database.syncMetaDao()), clock, changes)
    }

    override suspend fun prepare(): MigrationPreparation {
        val migrator = migrator() ?: return MigrationPreparation.Unavailable
        if (syncNow() !is SyncOutcome.Completed) return MigrationPreparation.Unavailable
        return migrator.inspect()?.let { MigrationPreparation.Ready(it) } ?: MigrationPreparation.NothingToMigrate
    }

    override suspend fun migrate(choice: ActiveChoice?): MigrationResult {
        val migrator = migrator() ?: return MigrationResult.NothingToMigrate
        return migrator.migrate(choice).also { afterMigration() }
    }

    private companion object {
        const val SWITCH_TIMEOUT_MS = 10_000L
    }
}
