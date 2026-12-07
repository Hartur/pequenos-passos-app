package app.pequenos.passos.api.dataexport;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.error.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DataExportService {
    private static final Duration REQUEST_INTERVAL = Duration.ofHours(24);
    private static final Duration FILE_LIFETIME = Duration.ofDays(7);

    private final DataExportRequestRepository requestRepository;
    private final UserAccountRepository accountRepository;
    private final ApplicationEventPublisher eventPublisher;

    public DataExportService(DataExportRequestRepository requestRepository,
            UserAccountRepository accountRepository, ApplicationEventPublisher eventPublisher) {
        this.requestRepository = requestRepository;
        this.accountRepository = accountRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ExportResponse request(UUID accountId) {
        UserAccount account = accountRepository.findByIdForUpdate(accountId).orElseThrow(this::unauthorized);
        Instant now = Instant.now();
        requestRepository.findFirstByAccount_IdOrderByCreatedAtDesc(accountId).ifPresent(previous -> {
            if (previous.getCreatedAt().isAfter(now.minus(REQUEST_INTERVAL))) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DATA_EXPORT_RATE_LIMITED",
                        "Uma solicitação de dados poderá ser feita novamente após 24 horas.");
            }
        });
        DataExportRequest request = requestRepository.save(new DataExportRequest(UUID.randomUUID(), account,
                now, now.plus(FILE_LIFETIME)));
        eventPublisher.publishEvent(new DataExportRequestedEvent(request.getId(), accountId));
        return response(request);
    }

    @Transactional(readOnly = true)
    public ExportResponse get(UUID accountId, UUID requestId) {
        DataExportRequest request = findOwned(accountId, requestId);
        requireNotExpired(request);
        return response(request);
    }

    @Transactional(readOnly = true)
    public DownloadPayload download(UUID accountId, UUID requestId) {
        DataExportRequest request = findOwned(accountId, requestId);
        requireNotExpired(request);
        if (request.getStatus() == DataExportStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "DATA_EXPORT_NOT_READY",
                    "O arquivo ainda está sendo preparado.");
        }
        if (request.getStatus() == DataExportStatus.FAILED || request.getFileBytes() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "DATA_EXPORT_FAILED",
                    "Não foi possível preparar o arquivo de dados.");
        }
        return new DownloadPayload(request.getFileBytes(), request.getId());
    }

    @Transactional
    public void markFailed(UUID requestId, UUID accountId) {
        requestRepository.findByIdAndAccount_Id(requestId, accountId)
                .filter(request -> request.getExpiresAt().isAfter(Instant.now()))
                .ifPresent(DataExportRequest::markFailed);
    }

    @Transactional
    public int removeExpired(Instant now) {
        var expired = requestRepository.findByExpiresAtLessThanEqual(now);
        if (!expired.isEmpty()) requestRepository.deleteAllInBatch(expired);
        return expired.size();
    }

    private DataExportRequest findOwned(UUID accountId, UUID requestId) {
        return requestRepository.findByIdAndAccount_Id(requestId, accountId).orElseThrow(this::notFound);
    }

    private void requireNotExpired(DataExportRequest request) {
        if (!request.getExpiresAt().isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.GONE, "DATA_EXPORT_EXPIRED", "O prazo para baixar este arquivo expirou.");
        }
    }

    private ExportResponse response(DataExportRequest request) {
        String downloadPath = request.getStatus() == DataExportStatus.READY
                ? "/api/v1/me/data-requests/" + request.getId() + "/download" : null;
        return new ExportResponse(request.getId(), request.getStatus(), request.getCreatedAt(),
                request.getExpiresAt(), downloadPath);
    }

    private ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "DATA_EXPORT_NOT_FOUND", "A solicitação de dados não foi encontrada.");
    }

    public record ExportResponse(UUID id, DataExportStatus status, Instant createdAt, Instant expiresAt,
            String downloadPath) { }
    public record DownloadPayload(byte[] bytes, UUID requestId) { }
}
