package app.pequenos.passos.android.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/** Esquema versão 1, exportado em `app/schemas`. Sem migrações até a primeira publicação. */
@Database(
    entities = [HabitEntity::class, HabitLogEntity::class, PreferenceEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun habitDao(): HabitDao
    abstract fun habitLogDao(): HabitLogDao
    abstract fun preferenceDao(): PreferenceDao

    companion object {
        const val NAME = "pequenos_passos.db"
    }
}
