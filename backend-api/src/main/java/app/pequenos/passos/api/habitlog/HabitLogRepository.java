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

    Optional<HabitLog> findByIdAndAccountIdAndHabitId(UUID id, UUID accountId, UUID habitId);

    List<HabitLog> findByAccountIdAndHabitIdAndRecordDateBetweenOrderByRecordDateAscCreatedAtAsc(
            UUID accountId, UUID habitId, LocalDate from, LocalDate to);

    long countByAccountIdAndHabitIdAndRecordDate(UUID accountId, UUID habitId, LocalDate recordDate);

    long countByAccountIdAndHabitIdAndRecordDateAndIdNot(
            UUID accountId, UUID habitId, LocalDate recordDate, UUID excludedId);

    @Query("select count(log) from HabitLog log where log.accountId = :accountId and log.recordDate = :recordDate and log.habit.hiddenAt is null")
    long countByAccountIdAndRecordDate(@Param("accountId") UUID accountId, @Param("recordDate") LocalDate recordDate);
}
