package app.pequenos.passos.api.habit;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HabitGoalHistoryRepository extends JpaRepository<HabitGoalHistory, UUID> {
    @Modifying
    @Query("update HabitGoalHistory history set history.validUntil = :validUntil "
            + "where history.habit.id = :habitId and history.accountId = :accountId and history.validUntil is null")
    int closeCurrent(@Param("accountId") UUID accountId, @Param("habitId") UUID habitId,
            @Param("validUntil") Instant validUntil);

    @Query("select history from HabitGoalHistory history where history.accountId = :accountId "
            + "order by history.habit.id asc, history.validFrom asc")
    List<HabitGoalHistory> findAllForExport(@Param("accountId") UUID accountId);
}
