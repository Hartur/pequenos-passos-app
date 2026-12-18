package app.pequenos.passos.android.data.repository

import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.PreferenceEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Preferências do aparelho, guardadas numa tabela simples do Room (observável, sem dependência extra). */
class PreferencesRepository(database: AppDatabase) {
    private val dao = database.preferenceDao()

    /** Abrir a complementação depois de registrar pela notificação. Padrão: ativado. */
    fun observeOpenDetailsAfterNotification(): Flow<Boolean> =
        dao.observe(OPEN_DETAILS_AFTER_NOTIFICATION).map { it?.toBooleanStrictOrNull() ?: true }

    suspend fun setOpenDetailsAfterNotification(enabled: Boolean) {
        dao.put(PreferenceEntity(OPEN_DETAILS_AFTER_NOTIFICATION, enabled.toString()))
    }

    private companion object {
        const val OPEN_DETAILS_AFTER_NOTIFICATION = "open_details_after_notification"
    }
}
