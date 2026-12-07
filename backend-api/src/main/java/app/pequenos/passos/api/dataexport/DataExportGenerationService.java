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

    @Transactional
    public void generate(UUID requestId, UUID accountId) {
        DataExportRequest request = requestRepository.findByIdAndAccount_Id(requestId, accountId).orElse(null);
        if (request == null || !request.getExpiresAt().isAfter(Instant.now())) return;
        request.markReady(zipFactory.create(accountId));
    }
}
