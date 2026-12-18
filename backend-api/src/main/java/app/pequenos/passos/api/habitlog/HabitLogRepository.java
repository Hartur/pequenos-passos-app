package app.pequenos.passos.api.habitlog;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HabitLogRepository extends JpaRepository<HabitLog, UUID> {
    List<HabitLog> findByAccountIdOrderByRecordDateAscCreatedAtAsc(UUID accountId);

    Optional<HabitLog> findByIdAndAccountId(UUID id, UUID accountId);

    /** Logs of visible habits changed after the cursor, oldest change first. */
    @Query("select log from HabitLog log where log.accountId = :accountId and log.changeSeq > :afterSeq " +
            "and log.habit.hiddenAt is null order by log.changeSeq asc")
    List<HabitLog> findChangedVisible(@Param("accountId") UUID accountId, @Param("afterSeq") long afterSeq,
            org.springframework.data.domain.Pageable page);

    Optional<HabitLog> findByIdAndAccountIdAndHabitId(UUID id, UUID accountId, UUID habitId);

    List<HabitLog> findByAccountIdAndHabitIdAndRecordDateBetweenOrderByRecordDateAscCreatedAtAsc(
            UUID accountId, UUID habitId, LocalDate from, LocalDate to);

    long countByAccountIdAndHabitIdAndRecordDate(UUID accountId, UUID habitId, LocalDate recordDate);

    long countByAccountIdAndHabitIdAndRecordDateAndIdNot(
            UUID accountId, UUID habitId, LocalDate recordDate, UUID excludedId);

    @Query("select count(log) from HabitLog log where log.accountId = :accountId and log.recordDate = :recordDate and log.habit.hiddenAt is null")
    long countByAccountIdAndRecordDate(@Param("accountId") UUID accountId, @Param("recordDate") LocalDate recordDate);

    /** Logs per non-hidden habit on the given date; habits without logs that day are absent. */
    @Query("select new app.pequenos.passos.api.habitlog.HabitDailyLogCount(habit.id, count(log)) " +
            "from HabitLog log join log.habit habit " +
            "where log.accountId = :accountId and log.recordDate = :recordDate and habit.hiddenAt is null " +
            "group by habit.id, habit.archivedAt, habit.createdAt " +
            "order by habit.archivedAt asc, habit.createdAt asc")
    List<HabitDailyLogCount> countPerHabitByAccountIdAndRecordDate(
            @Param("accountId") UUID accountId, @Param("recordDate") LocalDate recordDate);
}
