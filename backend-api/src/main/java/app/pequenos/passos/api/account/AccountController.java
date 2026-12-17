package app.pequenos.passos.api.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/me")
public class AccountController {
    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public AccountResponse getAccount(@AuthenticationPrincipal UUID accountId) {
        return toResponse(accountService.getAccount(accountId));
    }

    @PutMapping
    public AccountResponse updateAccount(@AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody UpdateAccountRequest request) {
        return toResponse(accountService.updateProfile(accountId, request.displayName(), request.timezone()));
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody ChangePasswordRequest request) {
        accountService.changePassword(accountId, request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteAccount(@AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody DeleteAccountRequest request) {
        accountService.deleteAccount(accountId, request.password());
        return ResponseEntity.noContent().build();
    }

    private AccountResponse toResponse(UserAccount account) {
        return new AccountResponse(account.getId(), account.getEmail(), account.getDisplayName(), account.getTimezone(),
                account.isEmailConfirmed(), account.getCreatedAt(), account.getUpdatedAt());
    }

    public record AccountResponse(UUID id, String email, String displayName, String timezone,
            boolean emailConfirmed, Instant createdAt, Instant updatedAt) { }
    public record UpdateAccountRequest(@Size(max = 80) String displayName, @Size(max = 64) String timezone) { }
    public record ChangePasswordRequest(@NotBlank String currentPassword,
            @NotBlank @Size(min = 12, max = 72) String newPassword) { }
    public record DeleteAccountRequest(@NotBlank @Size(max = 72) String password) { }
}
