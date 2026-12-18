package app.pequenos.passos.api.sync;

import app.pequenos.passos.api.habit.HabitController.HabitResponse;
import app.pequenos.passos.api.habitlog.HabitLogController.LogResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/** One change of the sync feed: the full current state of a habit or log, or a removal marker. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SyncChange(String type, UUID id, long changeSeq, boolean removed, long version, String reason,
        HabitResponse habit, LogResponse log) {

    public static SyncChange ofHabit(HabitResponse habit, long changeSeq) {
        return new SyncChange(SyncTombstoneRepository.HABIT, habit.id(), changeSeq, false, habit.version(), null,
                habit, null);
    }

    public static SyncChange ofLog(LogResponse log, long changeSeq) {
        return new SyncChange(SyncTombstoneRepository.HABIT_LOG, log.id(), changeSeq, false, log.version(), null,
                null, log);
    }

    public static SyncChange ofRemoval(SyncTombstoneRepository.Tombstone tombstone) {
        return new SyncChange(tombstone.entityType(), tombstone.entityId(), tombstone.changeSeq(), true,
                tombstone.version(), tombstone.reason(), null, null);
    }
}
