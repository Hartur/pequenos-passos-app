package app.pequenos.passos.api.dataexport;

import java.time.Instant;
import java.util.UUID;

public record PendingDataExport(UUID requestId, UUID accountId, Instant createdAt) { }
