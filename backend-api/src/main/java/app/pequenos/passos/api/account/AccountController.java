package app.pequenos.passos.api.account;

import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.auth.RefreshTokenRepository;
import app.pequenos.passos.api.error.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.transaction.annotation.Transactional;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping("/api/v1/me")
public class AccountController {
    private final UserAccountRepository accountRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;

    public AccountController(UserAccountRepository accountRepository, RefreshTokenRepository refreshTokenRepository,
            AuthService authService, PasswordEncoder passwordEncoder) {
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping
    public AccountResponse getAccount(@AuthenticationPrincipal UUID accountId) {
        return toResponse(findAccount(accountId));
    }

    @PutMapping
    @Transactional
    public AccountResponse updateAccount(@AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody UpdateAccountRequest request) {
        UserAccount account = findAccount(accountId);
        if (request.displayName() != null && request.displayName().trim().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISPLAY_NAME", "O nome de exibição não pode ficar vazio.");
        }
        String displayName = request.displayName() == null ? account.getDisplayName() : request.displayName().trim();
        String timezone = account.getTimezone();
        if (request.timezone() != null) {
            try {
                timezone = java.time.ZoneId.of(request.timezone()).getId();
            } catch (Exception exception) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIMEZONE", "O fuso horário informado é inválido.");
            }
        }
        account.updateProfile(displayName, timezone);
        return toResponse(account);
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(accountId, request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    @Transactional
    public ResponseEntity<Void> deleteAccount(@AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody DeleteAccountRequest request) {
        UserAccount account = findAccount(accountId);
        if (!passwordEncoder.matches(request.password(), account.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
        }
        refreshTokenRepository.revokeAllActiveForAccount(accountId);
        accountRepository.delete(account);
        return ResponseEntity.noContent().build();
    }

    private UserAccount findAccount(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas."));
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
