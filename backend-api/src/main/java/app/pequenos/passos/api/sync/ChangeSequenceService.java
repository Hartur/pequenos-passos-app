package app.pequenos.passos.api.sync;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands out the per-account change numbers used by the sync protocol. The {@code UPDATE} locks the account row until
 * the caller's transaction ends, so the numbers of one account follow the commit order and a device reading by
 * cursor can never skip a change. A global database sequence is deliberately not used for that reason.
 */
@Service
public class ChangeSequenceService {
    private final JdbcTemplate jdbcTemplate;

    public ChangeSequenceService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Reserves one number for a single changed row. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long next(UUID accountId) {
        return reserve(accountId, 1);
    }

    /** Reserves {@code count} consecutive numbers and returns the first one. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long reserve(UUID accountId, int count) {
        Long last = jdbcTemplate.queryForObject(
                "UPDATE app.user_account SET change_seq = change_seq + ? WHERE id = ? RETURNING change_seq",
                Long.class, count, accountId);
        if (last == null) throw new IllegalStateException("Account not found while allocating a change number.");
        return last - count + 1;
    }

    /** Gives every log of the habit a new version and a new change number, so devices receive them again. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int resendLogsOfHabit(UUID accountId, UUID habitId) {
        Integer total = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM app.habit_log WHERE account_id = ? AND habit_id = ?",
                Integer.class, accountId, habitId);
        if (total == null || total == 0) return 0;
        long first = reserve(accountId, total);
        jdbcTemplate.update("""
                UPDATE app.habit_log log SET version = log.version + 1, change_seq = numbered.seq
                FROM (SELECT id, ? + row_number() OVER (ORDER BY created_at, id) - 1 AS seq
                      FROM app.habit_log WHERE account_id = ? AND habit_id = ?) numbered
                WHERE log.id = numbered.id
                """, first, accountId, habitId);
        return total;
    }
}
