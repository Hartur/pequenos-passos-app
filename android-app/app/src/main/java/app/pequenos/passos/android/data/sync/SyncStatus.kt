package app.pequenos.passos.android.data.sync

import java.time.Instant

/** Estado da sincronização para a tela Mais (a interface vem na etapa de Mais com conta). */
sealed interface SyncStatus {
    /** Modo sem conta: nada a sincronizar. */
    data object NoAccount : SyncStatus

    /** A sessão expirou: o app segue registrando, mas só sincroniza depois de entrar de novo. */
    data object SessionExpired : SyncStatus

    /** A última tentativa não chegou ao servidor (sem rede ou servidor fora do ar). */
    data object Unavailable : SyncStatus

    /** Há [count] alterações locais ainda não enviadas. */
    data class Pending(val count: Int) : SyncStatus

    data class Synced(val lastSyncAt: Instant?) : SyncStatus
}
