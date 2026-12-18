package app.pequenos.passos.android.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * Esquema versão 2, exportado em `app/schemas`. Há um arquivo por modo: [NAME] sem conta e [accountName] por conta.
 * O esquema ainda não foi publicado, então muda no lugar (D6); a versão sobe para 2 e só o build de depuração
 * recria o banco.
 */
@Database(
    entities = [
        HabitEntity::class, HabitLogEntity::class, PreferenceEntity::class,
        SyncMetaEntity::class, SyncIssueEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun habitDao(): HabitDao
    abstract fun habitLogDao(): HabitLogDao
    abstract fun preferenceDao(): PreferenceDao
    abstract fun syncMetaDao(): SyncMetaDao

    companion object {
        /** Banco do modo sem conta. */
        const val NAME = "pequenos_passos.db"

        /** Banco da conta [accountId]. */
        fun accountName(accountId: String) = "account-$accountId.db"
    }
}
