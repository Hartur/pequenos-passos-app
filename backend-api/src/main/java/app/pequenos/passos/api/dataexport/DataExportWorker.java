package app.pequenos.passos.api.dataexport;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class DataExportWorker {
    private static final Logger logger = LoggerFactory.getLogger(DataExportWorker.class);
    private static final int RECOVERY_BATCH_SIZE = 20;

    private final DataExportGenerationService generationService;
    private final DataExportRequestRepository requestRepository;
    private final TaskExecutor executor;
    private final Duration staleAfter;
    private final Duration failAfter;

    public DataExportWorker(DataExportGenerationService generationService,
            DataExportRequestRepository requestRepository,
            @Qualifier("dataExportExecutor") TaskExecutor executor,
            @Value("${data-export.recovery.stale-after:10m}") Duration staleAfter,
            @Value("${data-export.recovery.fail-after:1h}") Duration failAfter) {
        if (staleAfter.isNegative() || failAfter.compareTo(staleAfter) <= 0) {
            throw new IllegalStateException("data-export.recovery.fail-after deve ser maior que stale-after.");
        }
        this.generationService = generationService;
        this.requestRepository = requestRepository;
        this.executor = executor;
        this.staleAfter = staleAfter;
        this.failAfter = failAfter;
    }

    /**
     * Agenda a geração depois do commit da solicitação. Se a fila estiver cheia, a solicitação continua pendente
     * e a recuperação periódica a gera depois.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRequested(DataExportRequestedEvent event) {
        try {
            executor.execute(() -> generate(event.requestId(), event.accountId()));
        } catch (TaskRejectedException exception) {
            logger.warn("Geração de exportação de dados adiada para a recuperação requestId={}", event.requestId());
        }
    }

    /**
     * Gera de novo as solicitações pendentes há mais de {@code staleAfter} (evento perdido por reinício ou fila
     * cheia) e marca como falha as pendentes há mais de {@code failAfter}.
     */
    public void recoverStale(Instant now) {
        List<PendingDataExport> stale = requestRepository.findStalePending(now.minus(staleAfter), now,
                Limit.of(RECOVERY_BATCH_SIZE));
        for (PendingDataExport request : stale) {
            if (!request.createdAt().isAfter(now.minus(failAfter))) {
                if (generationService.markFailed(request.requestId(), request.accountId())) {
                    logger.warn("Exportação de dados pendente por tempo excessivo marcada como falha requestId={}",
                            request.requestId());
                }
            } else {
                generate(request.requestId(), request.accountId());
            }
        }
    }

    private void generate(UUID requestId, UUID accountId) {
        try {
            generationService.generate(requestId, accountId);
        } catch (RuntimeException exception) {
            generationService.markFailed(requestId, accountId);
            logger.warn("Falha ao gerar exportação de dados requestId={} errorType={}",
                    requestId, exception.getClass().getSimpleName());
        }
    }
}
