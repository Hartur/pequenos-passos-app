package app.pequenos.passos.api.dataexport;

import java.util.UUID;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/me/data-requests")
public class DataExportController {
    private final DataExportService dataExportService;

    public DataExportController(DataExportService dataExportService) {
        this.dataExportService = dataExportService;
    }

    @PostMapping
    @Operation(summary = "Solicitar uma cópia dos dados pessoais em CSV")
    public ResponseEntity<DataExportService.ExportResponse> request(@AuthenticationPrincipal UUID accountId) {
        return ResponseEntity.accepted().body(dataExportService.request(accountId));
    }

    @GetMapping("/{requestId}")
    @Operation(summary = "Consultar o andamento de uma exportação de dados")
    public DataExportService.ExportResponse get(@AuthenticationPrincipal UUID accountId,
            @PathVariable UUID requestId) {
        return dataExportService.get(accountId, requestId);
    }

    @GetMapping("/{requestId}/download")
    @Operation(summary = "Baixar a exportação de dados ainda disponível")
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal UUID accountId,
            @PathVariable UUID requestId) {
        DataExportService.DownloadPayload payload = dataExportService.download(accountId, requestId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("dados-pequenos-passos-" + payload.requestId() + ".zip")
                        .build().toString())
                .body(payload.bytes());
    }
}
