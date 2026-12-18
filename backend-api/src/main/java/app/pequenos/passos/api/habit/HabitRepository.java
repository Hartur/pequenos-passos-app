package app.pequenos.passos.api.habit;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import app.pequenos.passos.api.subscription.ActiveHabitCandidate;

public interface HabitRepository extends JpaRepository<Habit, UUID> {
    List<Habit> findByAccount_IdOrderByCreatedAtAsc(UUID accountId);

    List<Habit> findByAccountIdAndHiddenAtIsNullOrderByArchivedAtAscCreatedAtAsc(UUID accountId);

    /** Includes hidden habits; used by the sync push to tell "hidden" from "absent". */
    Optional<Habit> findByIdAndAccountId(UUID id, UUID accountId);

    /** Visible habits changed after the cursor, oldest change first (hidden ones travel as tombstones). */
    @Query("select habit from Habit habit where habit.account.id = :accountId and habit.changeSeq > :afterSeq " +
            "and habit.hiddenAt is null order by habit.changeSeq asc")
    List<Habit> findChangedVisible(@Param("accountId") UUID accountId, @Param("afterSeq") long afterSeq,
            org.springframework.data.domain.Pageable page);

    Optional<Habit> findByIdAndAccountIdAndHiddenAtIsNull(UUID id, UUID accountId);

    Optional<Habit> findByIdAndAccountIdAndArchivedAtIsNullAndHiddenAtIsNull(UUID id, UUID accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select habit from Habit habit where habit.id = :id and habit.account.id = :accountId and habit.hiddenAt is null")
    Optional<Habit> findByIdAndAccountIdForUpdate(@Param("id") UUID id, @Param("accountId") UUID accountId);

    long countByAccountIdAndArchivedAtIsNullAndHiddenAtIsNull(UUID accountId);

    @Query("select count(habit) from Habit habit where habit.account.id = :accountId and habit.archivedAt is null and habit.hiddenAt is null")
    long countByAccountIdAndArchivedAtIsNull(@Param("accountId") UUID accountId);

    List<Habit> findByAccountIdAndHiddenAtIsNull(UUID accountId);

    List<Habit> findByAccountIdAndArchivedAtIsNullAndHiddenAtIsNull(UUID accountId);

    List<Habit> findByAccountIdAndHiddenAtIsNotNull(UUID accountId);

    List<Habit> findByAccountIdAndRemovalScheduledAtLessThanEqual(UUID accountId, Instant now);

    List<Habit> findByAccountIdAndRemovalScheduledAtIsNotNull(UUID accountId);

    List<Habit> findByRemovalScheduledAtLessThanEqualAndHiddenAtIsNotNullOrderByRemovalScheduledAtAsc(Instant now);

    @Query("select distinct habit.account.id from Habit habit where habit.removalScheduledAt <= :now")
    List<UUID> findAccountIdsWithDueRemoval(@Param("now") Instant now);

    @Query("select new app.pequenos.passos.api.subscription.ActiveHabitCandidate(habit.id, habit.name, habit.category, max(log.recordDate), habit.removalScheduledAt) " +
            "from Habit habit left join HabitLog log on log.habit = habit " +
            "where habit.account.id = :accountId and habit.hiddenAt is null and habit.archivedAt is null " +
            "group by habit.id, habit.name, habit.category, habit.removalScheduledAt " +
            "order by max(log.recordDate) desc, habit.name asc")
    List<ActiveHabitCandidate> findActiveHabitCandidates(@Param("accountId") UUID accountId);

    @Query(value = "select h.id from app.habit h left join app.habit_log l on l.habit_id = h.id and l.account_id = h.account_id " +
            "where h.account_id = :accountId and h.hidden_at is null and h.archived_at is null " +
            "group by h.id, h.created_at " +
            "order by max(l.record_date) desc nulls last, h.created_at asc, h.id asc limit 1", nativeQuery = true)
    Optional<UUID> findHabitToKeepWhenChoiceExpires(@Param("accountId") UUID accountId);
}
