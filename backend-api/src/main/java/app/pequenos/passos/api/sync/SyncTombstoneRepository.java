package app.pequenos.passos.api.sync;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SyncTombstoneRepository {
    public static final String HABIT = "HABIT";
    public static final String HABIT_LOG = "HABIT_LOG";
    public static final String DELETED = "DELETED";
    public static final String HIDDEN = "HIDDEN";

    private final JdbcTemplate jdbcTemplate;

    public SyncTombstoneRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Records (or replaces) the removal marker of an entity. */
    public void record(UUID accountId, String entityType, UUID entityId, String reason, long version, long changeSeq) {
        jdbcTemplate.update("""
                INSERT INTO app.sync_tombstone (account_id, entity_type, entity_id, reason, version, change_seq, created_at)
                VALUES (?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (account_id, entity_type, entity_id)
                DO UPDATE SET reason = EXCLUDED.reason, version = EXCLUDED.version,
                              change_seq = EXCLUDED.change_seq, created_at = EXCLUDED.created_at
                """, accountId, entityType, entityId, reason, version, changeSeq);
    }

    /** Removes the marker, e.g. when an entity is created again with the same identifier. */
    public void clear(UUID accountId, String entityType, UUID entityId) {
        jdbcTemplate.update(
                "DELETE FROM app.sync_tombstone WHERE account_id = ? AND entity_type = ? AND entity_id = ?",
                accountId, entityType, entityId);
    }

    /** The marker of one entity, if any. */
    public Optional<Tombstone> find(UUID accountId, String entityType, UUID entityId) {
        return jdbcTemplate.query("""
                SELECT entity_type, entity_id, reason, version, change_seq FROM app.sync_tombstone
                WHERE account_id = ? AND entity_type = ? AND entity_id = ?
                """, (rs, row) -> new Tombstone(rs.getString("entity_type"), (UUID) rs.getObject("entity_id"),
                rs.getString("reason"), rs.getLong("version"), rs.getLong("change_seq")),
                accountId, entityType, entityId).stream().findFirst();
    }

    /** Markers with a change number above {@code afterSeq}, oldest first. */
    public List<Tombstone> findAfter(UUID accountId, long afterSeq, int limit) {
        return jdbcTemplate.query("""
                SELECT entity_type, entity_id, reason, version, change_seq FROM app.sync_tombstone
                WHERE account_id = ? AND change_seq > ? ORDER BY change_seq LIMIT ?
                """, (rs, row) -> new Tombstone(rs.getString("entity_type"), (UUID) rs.getObject("entity_id"),
                rs.getString("reason"), rs.getLong("version"), rs.getLong("change_seq")),
                accountId, afterSeq, limit);
    }

    public record Tombstone(String entityType, UUID entityId, String reason, long version, long changeSeq) { }
}
