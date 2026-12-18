package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;

import app.pequenos.passos.api.habit.HabitService;
import app.pequenos.passos.api.sync.SyncService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "sync.tombstone-retention=P1D"
})
class SyncTombstoneRetentionIntegrationTests extends SyncTestSupport {
    @Autowired SyncService syncService;

    @Test
    void purgesExpiredMarkersAdvancesTheCutAndAsksOldCursorsToReset() throws Exception {
        Account account = createAccount();
        upgrade(account);
        UUID oldHabit = UUID.randomUUID();
        UUID recentHabit = UUID.randomUUID();
        habitService.create(account.id(), habitData(oldHabit, "Antigo"));
        habitService.create(account.id(), habitData(recentHabit, "Recente"));
        habitService.delete(account.id(), oldHabit);
        habitService.delete(account.id(), recentHabit);
        long oldSeq = markerSeq(account.id(), oldHabit);
        jdbc.update("update app.sync_tombstone set created_at = ? where entity_id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(3 * 86_400)), oldHabit);

        Account other = createAccount();
        UUID otherHabit = UUID.randomUUID();
        habitService.create(other.id(), habitData(otherHabit, "Outra conta"));
        habitService.delete(other.id(), otherHabit);

        int purged = syncService.purgeExpiredTombstones(Instant.now());

        assertThat(purged).isEqualTo(1);
        assertThat(markerCount(account.id(), oldHabit)).isZero();
        assertThat(markerCount(account.id(), recentHabit)).isEqualTo(1);
        assertThat(markerCount(other.id(), otherHabit)).isEqualTo(1);
        assertThat(purgedThrough(account.id())).isEqualTo(oldSeq);
        assertThat(purgedThrough(other.id())).isZero();

        String reset = getChangesBody(account, "?cursor=" + (oldSeq - 1));
        assertThat(this.<Boolean>read(reset, "$.resetRequired")).isTrue();
        assertThat(this.<Integer>read(reset, "$.changes.length()")).isZero();
        String upToDate = getChangesBody(account, "?cursor=" + oldSeq);
        assertThat(this.<Boolean>read(upToDate, "$.resetRequired")).isFalse();
        assertThat(this.<Integer>read(upToDate, "$.changes.length()")).isEqualTo(1);
        String fresh = getChangesBody(account, "");
        assertThat(this.<Boolean>read(fresh, "$.resetRequired")).isFalse();

        assertThat(syncService.purgeExpiredTombstones(Instant.now())).isZero();
        assertThat(purgedThrough(account.id())).isEqualTo(oldSeq);
    }

    private long markerSeq(UUID accountId, UUID entityId) {
        return jdbc.queryForObject("select change_seq from app.sync_tombstone where account_id = ? and entity_id = ?",
                Long.class, accountId, entityId);
    }

    private int markerCount(UUID accountId, UUID entityId) {
        return jdbc.queryForObject("select count(*) from app.sync_tombstone where account_id = ? and entity_id = ?",
                Integer.class, accountId, entityId);
    }

    private long purgedThrough(UUID accountId) {
        return jdbc.queryForObject("select sync_purged_through_seq from app.user_account where id = ?",
                Long.class, accountId);
    }

    private HabitService.HabitData habitData(UUID id, String name) {
        return new HabitService.HabitData(id, name, null, null, null, null, null, List.of(), null, null,
                LocalDate.now());
    }
}
