package app.pequenos.passos.api.dataexport;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DataExportRequestRepository extends JpaRepository<DataExportRequest, UUID> {
    Optional<DataExportRequest> findByIdAndAccount_Id(UUID id, UUID accountId);

    Optional<DataExportRequest> findFirstByAccount_IdOrderByCreatedAtDesc(UUID accountId);

    List<DataExportRequest> findByExpiresAtLessThanEqual(Instant now);
}
