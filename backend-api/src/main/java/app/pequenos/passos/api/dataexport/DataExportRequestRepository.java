package app.pequenos.passos.api.dataexport;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DataExportRequestRepository extends JpaRepository<DataExportRequest, UUID> {
    Optional<DataExportRequest> findByIdAndAccount_Id(UUID id, UUID accountId);

    boolean existsByAccount_IdAndStatusNotAndCreatedAtAfter(UUID accountId, DataExportStatus status, Instant after);

    List<DataExportRequest> findByExpiresAtLessThanEqual(Instant now);

    /**
     * Reserva a solicitação pendente para geração. Retorna vazio quando ela já não está pendente ou quando
     * outra execução (o processamento assíncrono ou a recuperação) já a reservou.
     */
    @Query(value = "select * from app.data_export_request where id = :id and account_id = :accountId " +
            "and status = 'PENDING' for update skip locked", nativeQuery = true)
    Optional<DataExportRequest> lockPending(@Param("id") UUID id, @Param("accountId") UUID accountId);

    @Query("select new app.pequenos.passos.api.dataexport.PendingDataExport(request.id, request.account.id, request.createdAt) " +
            "from DataExportRequest request where request.status = app.pequenos.passos.api.dataexport.DataExportStatus.PENDING " +
            "and request.createdAt <= :createdBefore and request.expiresAt > :now order by request.createdAt asc")
    List<PendingDataExport> findStalePending(@Param("createdBefore") Instant createdBefore,
            @Param("now") Instant now, Limit limit);
}
