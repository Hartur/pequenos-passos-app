package app.pequenos.passos.api.dataexport;

import java.util.UUID;

public record DataExportRequestedEvent(UUID requestId, UUID accountId) { }
