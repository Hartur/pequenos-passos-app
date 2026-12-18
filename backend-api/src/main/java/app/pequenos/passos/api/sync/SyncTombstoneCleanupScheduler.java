package app.pequenos.passos.api.sync;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SyncTombstoneCleanupScheduler {
    private static final Logger logger = LoggerFactory.getLogger(SyncTombstoneCleanupScheduler.class);

    private final SyncService syncService;

    public SyncTombstoneCleanupScheduler(SyncService syncService) {
        this.syncService = syncService;
    }

    @Scheduled(cron = "${sync.tombstone-cleanup-cron:0 45 2 * * *}")
    public void purgeExpiredTombstones() {
        int purged = syncService.purgeExpiredTombstones(Instant.now());
        if (purged > 0) logger.info("Marcações de sincronização removidas: {}", purged);
    }
}
