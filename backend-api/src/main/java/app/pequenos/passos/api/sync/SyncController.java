package app.pequenos.passos.api.sync;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/sync/changes")
public class SyncController {
    private final SyncService syncService;
    private final SyncPushService pushService;

    public SyncController(SyncService syncService, SyncPushService pushService) {
        this.syncService = syncService;
        this.pushService = pushService;
    }

    @GetMapping
    public SyncService.Page changes(@AuthenticationPrincipal UUID accountId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "200") @Min(1) @Max(500) int limit) {
        return syncService.changes(accountId, cursor, limit);
    }

    @PostMapping
    public SyncPush.Response push(@AuthenticationPrincipal UUID accountId, @Valid @RequestBody SyncPush.Request request) {
        return new SyncPush.Response(pushService.push(accountId, request.items()));
    }
}
