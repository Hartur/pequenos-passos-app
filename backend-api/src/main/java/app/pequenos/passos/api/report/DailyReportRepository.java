package app.pequenos.passos.api.report;

import app.pequenos.passos.api.domain.habit.HabitFrequency;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import app.pequenos.passos.api.habit.Habit;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Read-only queries for the daily report; ownership is always supplied by the authenticated account. */
public interface DailyReportRepository extends Repository<Habit, UUID> {

    @Query("""
            select habit.id as habitId, habit.name as name, habit.frequency as frequency,
                   habit.daysOfWeekMask as daysOfWeekMask, habit.archivedAt as archivedAt
            from Habit habit
            where habit.account.id = :accountId and habit.hiddenAt is null
            order by habit.archivedAt asc, habit.createdAt asc
            """)
    List<ReportHabitRow> findVisibleHabits(@Param("accountId") UUID accountId);

    @Query("""
            select log.habit.id as habitId, log.recordDate as recordDate, log.status as status,
                   log.declaredAt as declaredAt
            from HabitLog log
            where log.accountId = :accountId and log.recordDate between :fromDate and :toDate
                  and log.habit.hiddenAt is null
            order by log.habit.id asc, log.recordDate asc, log.declaredAt asc, log.id asc
            """)
    List<ReportLogRow> findVisibleLogs(@Param("accountId") UUID accountId,
            @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);

    interface ReportHabitRow {
        UUID getHabitId();
        String getName();
        HabitFrequency getFrequency();
        short getDaysOfWeekMask();
        Instant getArchivedAt();
    }

    interface ReportLogRow {
        UUID getHabitId();
        LocalDate getRecordDate();
        HabitLogStatus getStatus();
        Instant getDeclaredAt();
    }
}
