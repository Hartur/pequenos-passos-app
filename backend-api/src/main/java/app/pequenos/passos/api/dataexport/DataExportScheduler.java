package app.pequenos.passos.api.dataexport;

import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DataExportScheduler {
    private final DataExportService dataExportService;

    public DataExportScheduler(DataExportService dataExportService) {
        this.dataExportService = dataExportService;
    }

    @Scheduled(cron = "${data-export.cleanup-cron:0 45 2 * * *}")
    public void removeExpiredExports() {
        dataExportService.removeExpired(Instant.now());
    }
}
