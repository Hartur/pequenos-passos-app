package app.pequenos.passos.api.dataexport;

import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DataExportScheduler {
    private final DataExportService dataExportService;
    private final DataExportWorker dataExportWorker;

    public DataExportScheduler(DataExportService dataExportService, DataExportWorker dataExportWorker) {
        this.dataExportService = dataExportService;
        this.dataExportWorker = dataExportWorker;
    }

    @Scheduled(cron = "${data-export.cleanup-cron:0 45 2 * * *}")
    public void removeExpiredExports() {
        dataExportService.removeExpired(Instant.now());
    }

    @Scheduled(cron = "${data-export.recovery-cron:0 */5 * * * *}")
    public void recoverStaleExports() {
        dataExportWorker.recoverStale(Instant.now());
    }
}
