package app.pequenos.passos.api.dataexport;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class DataExportWorker {
    private static final Logger logger = LoggerFactory.getLogger(DataExportWorker.class);

    private final DataExportGenerationService generationService;
    private final DataExportService dataExportService;

    public DataExportWorker(DataExportGenerationService generationService, DataExportService dataExportService) {
        this.generationService = generationService;
        this.dataExportService = dataExportService;
    }

    @Async("dataExportExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void generate(DataExportRequestedEvent event) {
        try {
            generationService.generate(event.requestId(), event.accountId());
        } catch (RuntimeException exception) {
            dataExportService.markFailed(event.requestId(), event.accountId());
            logger.warn("Falha ao gerar exportação de dados requestId={} errorType={}",
                    event.requestId(), exception.getClass().getSimpleName());
        }
    }
}
