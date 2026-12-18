package app.pequenos.passos.android.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface HabitDao {
    /** Ativos primeiro, depois arquivados; do mais antigo para o mais novo. */
    @Query("SELECT * FROM habit WHERE deletedAt IS NULL ORDER BY archivedAt IS NOT NULL, createdAt, id")
    fun observeAll(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habit WHERE id = :id AND deletedAt IS NULL")
    fun observeById(id: UUID): Flow<HabitEntity?>

    @Query("SELECT * FROM habit WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: UUID): HabitEntity?

    @Query("SELECT * FROM habit WHERE deletedAt IS NULL")
    suspend fun getAll(): List<HabitEntity>

    @Query("SELECT COUNT(*) FROM habit WHERE archivedAt IS NULL AND deletedAt IS NULL")
    suspend fun countActive(): Int

    @Insert
    suspend fun insert(habit: HabitEntity)

    @Update
    suspend fun update(habit: HabitEntity)

    @Delete
    suspend fun delete(habit: HabitEntity)

    @Query("SELECT COUNT(*) FROM habit WHERE syncState = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    /** O que a conta ainda não tem: pendente ou recusado (`BLOCKED`, mesmo com o aviso dispensado). Sair descarta tudo isso. */
    @Query("SELECT COUNT(*) FROM habit WHERE syncState IN ('PENDING', 'BLOCKED')")
    fun observeUnsyncedCount(): Flow<Int>

    /** Sincronização: inclui marcas de remoção, que as demais consultas escondem. */
    @Query("SELECT * FROM habit WHERE id = :id")
    suspend fun getByIdIncludingDeleted(id: UUID): HabitEntity?

    @Query("SELECT * FROM habit WHERE syncState = 'PENDING' ORDER BY createdAt, id")
    suspend fun getPending(): List<HabitEntity>

    /** Hábitos sem edição local pendente (candidatos à limpeza do `resetRequired`). */
    @Query("SELECT * FROM habit WHERE syncState = 'SYNCED'")
    suspend fun getSynced(): List<HabitEntity>
}

@Dao
interface HabitLogDao {
    @Query("SELECT * FROM habit_log WHERE recordDate = :date AND deletedAt IS NULL ORDER BY declaredAt, id")
    fun observeByDate(date: LocalDate): Flow<List<HabitLogEntity>>

    @Query(
        "SELECT * FROM habit_log WHERE recordDate BETWEEN :from AND :to AND deletedAt IS NULL " +
            "ORDER BY recordDate, declaredAt, id",
    )
    fun observeBetween(from: LocalDate, to: LocalDate): Flow<List<HabitLogEntity>>

    /** Histórico de um hábito: do dia mais recente para o mais antigo. */
    @Query(
        "SELECT * FROM habit_log WHERE habitId = :habitId AND deletedAt IS NULL " +
            "ORDER BY recordDate DESC, declaredAt DESC, id",
    )
    fun observeByHabit(habitId: UUID): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_log WHERE habitId = :habitId AND recordDate = :date AND deletedAt IS NULL ORDER BY declaredAt, id")
    suspend fun getForDay(habitId: UUID, date: LocalDate): List<HabitLogEntity>

    @Query("SELECT * FROM habit_log WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: UUID): HabitLogEntity?

    /** Inclui marcas de remoção: o id de um registro só é reaproveitado reabrindo a linha da exclusão pendente. */
    @Query("SELECT * FROM habit_log WHERE id = :id")
    suspend fun getByIdIncludingDeleted(id: UUID): HabitLogEntity?

    /** Registros existentes do hábito no dia, sem contar [excludingId] (o que está sendo corrigido). */
    @Query(
        "SELECT COUNT(*) FROM habit_log WHERE habitId = :habitId AND recordDate = :date " +
            "AND deletedAt IS NULL AND id != :excludingId",
    )
    suspend fun countForDay(habitId: UUID, date: LocalDate, excludingId: UUID): Int

    @Insert
    suspend fun insert(log: HabitLogEntity)

    @Update
    suspend fun update(log: HabitLogEntity)

    @Delete
    suspend fun delete(log: HabitLogEntity)

    @Query("DELETE FROM habit_log WHERE habitId = :habitId")
    suspend fun deleteByHabit(habitId: UUID)

    @Query("SELECT COUNT(*) FROM habit_log WHERE syncState = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    /** O que a conta ainda não tem: pendente ou recusado (`BLOCKED`, mesmo com o aviso dispensado). Sair descarta tudo isso. */
    @Query("SELECT COUNT(*) FROM habit_log WHERE syncState IN ('PENDING', 'BLOCKED')")
    fun observeUnsyncedCount(): Flow<Int>

    @Query("SELECT * FROM habit_log WHERE syncState = 'PENDING' ORDER BY declaredAt, id")
    suspend fun getPending(): List<HabitLogEntity>

    @Query("SELECT * FROM habit_log WHERE habitId = :habitId")
    suspend fun getByHabitIncludingDeleted(habitId: UUID): List<HabitLogEntity>

    @Query("SELECT * FROM habit_log WHERE syncState = 'SYNCED'")
    suspend fun getSynced(): List<HabitLogEntity>
}

@Dao
interface SyncMetaDao {
    @Query("SELECT * FROM sync_meta WHERE id = 0")
    fun observe(): Flow<SyncMetaEntity?>

    @Query("SELECT * FROM sync_meta WHERE id = 0")
    suspend fun get(): SyncMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(meta: SyncMetaEntity)

    @Query("DELETE FROM sync_issue WHERE id = :id")
    suspend fun deleteIssue(id: Long)

    @Query("SELECT * FROM sync_issue ORDER BY createdAt, id")
    fun observeIssues(): Flow<List<SyncIssueEntity>>

    @Insert
    suspend fun insertIssue(issue: SyncIssueEntity): Long

    /** Uma pendência por entidade e motivo: a nova substitui a anterior, com o conteúdo local mais recente. */
    @Query("DELETE FROM sync_issue WHERE entityId = :entityId AND code = :code")
    suspend fun deleteIssues(entityId: UUID, code: String)

    @Query("SELECT * FROM sync_issue ORDER BY createdAt, id")
    suspend fun getIssues(): List<SyncIssueEntity>
}

@Dao
interface PreferenceDao {
    @Query("SELECT value FROM app_preference WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(preference: PreferenceEntity)
}
