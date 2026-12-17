package app.pequenos.passos.api.account;

import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.auth.RefreshTokenRepository;
import app.pequenos.passos.api.domain.account.AccountProfilePolicy;
import app.pequenos.passos.api.domain.account.AccountProfilePolicy.Profile;
import app.pequenos.passos.api.domain.account.AccountProfileViolation;
import app.pequenos.passos.api.error.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final UserAccountRepository accountRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final AccountProfilePolicy profilePolicy = new AccountProfilePolicy();

    public AccountService(UserAccountRepository accountRepository, RefreshTokenRepository refreshTokenRepository,
            AuthService authService, PasswordEncoder passwordEncoder) {
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public UserAccount getAccount(UUID accountId) {
        return findAccount(accountId);
    }

    @Transactional
    public UserAccount updateProfile(UUID accountId, String displayName, String timezone) {
        UserAccount account = findAccount(accountId);
        Profile updated;
        try {
            updated = profilePolicy.applyUpdate(
                    new Profile(account.getDisplayName(), account.getTimezone()), displayName, timezone);
        } catch (AccountProfileViolation violation) {
            throw AccountProfileErrors.toApiException(violation);
        }
        account.updateProfile(updated.displayName(), updated.timezone());
        return account;
    }

    public void changePassword(UUID accountId, String currentPassword, String newPassword) {
        authService.changePassword(accountId, currentPassword, newPassword);
    }

    @Transactional
    public void deleteAccount(UUID accountId, String password) {
        UserAccount account = findAccount(accountId);
        if (!passwordEncoder.matches(password, account.getPasswordHash())) {
            throw invalidCredentials();
        }
        refreshTokenRepository.revokeAllActiveForAccount(accountId);
        accountRepository.delete(account);
    }

    private UserAccount findAccount(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow(this::invalidCredentials);
    }

    private ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
    }
}
