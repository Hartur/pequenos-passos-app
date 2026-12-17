package app.pequenos.passos.api.dataexport;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DataExportGenerationService {
    private final DataExportRequestRepository requestRepository;
    private final DataExportZipFactory zipFactory;

    public DataExportGenerationService(DataExportRequestRepository requestRepository, DataExportZipFactory zipFactory) {
        this.requestRepository = requestRepository;
        this.zipFactory = zipFactory;
    }

    /**
     * Gera o arquivo da solicitação se ela ainda estiver pendente e não estiver reservada por outra execução.
     * A reserva é o bloqueio da linha, mantido até o fim da transação; uma falha desfaz a transação e mantém
     * a solicitação pendente.
     *
     * @return {@code true} se o arquivo foi gerado nesta chamada
     */
    @Transactional
    public boolean generate(UUID requestId, UUID accountId) {
        DataExportRequest request = requestRepository.lockPending(requestId, accountId).orElse(null);
        if (request == null || !request.getExpiresAt().isAfter(Instant.now())) return false;
        request.markReady(zipFactory.create(accountId));
        return true;
    }

    /**
     * Marca como falha a solicitação ainda pendente que não estiver reservada por outra execução.
     *
     * @return {@code true} se a solicitação foi marcada como falha nesta chamada
     */
    @Transactional
    public boolean markFailed(UUID requestId, UUID accountId) {
        DataExportRequest request = requestRepository.lockPending(requestId, accountId).orElse(null);
        if (request == null) return false;
        request.markFailed();
        return true;
    }
}
