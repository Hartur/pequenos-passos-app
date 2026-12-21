package app.pequenos.passos.api.auth;

import app.pequenos.passos.api.account.AccountProfileErrors;
import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.account.AccountProfilePolicy;
import app.pequenos.passos.api.domain.account.AccountProfileViolation;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.security.AccessTokenService;
import app.pequenos.passos.api.security.AccessTokenService.IssuedAccessToken;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final UserAccountRepository accountRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService tokenService;
    private final EmailConfirmationService emailConfirmationService;
    /** Checked when the email has no account, so a login costs one hash check whether or not the account exists. */
    private final String dummyPasswordHash;
    private final AccountProfilePolicy profilePolicy = new AccountProfilePolicy();

    public AuthService(UserAccountRepository accountRepository, RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder, AccessTokenService tokenService, EmailConfirmationService emailConfirmationService) {
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.emailConfirmationService = emailConfirmationService;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public void registerPending(String email, String password, String displayName, String timezone,
            String acceptedTermsVersion) {
        if (!TermsOfUse.isCurrent(acceptedTermsVersion)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TERMS_NOT_ACCEPTED",
                    "Aceite os Termos de Uso e a Política de Privacidade para criar a conta.");
        }
        String normalizedEmail = normalizeEmail(email);
        validatePassword(password);
        if (accountRepository.existsByEmail(normalizedEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EMAIL_ALREADY_REGISTERED", "Já existe uma conta com este e-mail.");
        }
        UserAccount account = new UserAccount(UUID.randomUUID(), normalizedEmail, passwordEncoder.encode(password),
                displayName, normalizeTimezone(timezone));
        account.acceptTerms(TermsOfUse.CURRENT_VERSION, Instant.now());
        accountRepository.save(account);
        emailConfirmationService.sendConfirmation(account);
    }

    @Transactional
    public SessionTokens register(String email, String password, String displayName, String timezone) {
        String normalizedEmail = normalizeEmail(email);
        validatePassword(password);
        if (accountRepository.existsByEmail(normalizedEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EMAIL_ALREADY_REGISTERED", "Já existe uma conta com este e-mail.");
        }
        UserAccount account = new UserAccount(UUID.randomUUID(), normalizedEmail, passwordEncoder.encode(password),
                displayName, normalizeTimezone(timezone));
        // This internal session-creation path is retained for trusted application flows and test fixtures.
        // It has no consent step of its own, so it records the current terms as a registration through the API would.
        account.acceptTerms(TermsOfUse.CURRENT_VERSION, Instant.now());
        account.confirmEmail();
        accountRepository.save(account);
        return issueSession(account);
    }

    @Transactional
    public SessionTokens login(String email, String password) {
        UserAccount account = accountRepository.findByEmail(normalizeEmail(email)).orElse(null);
        if (account == null) {
            passwordEncoder.matches(password, dummyPasswordHash);
            throw invalidCredentials();
        }
        if (!passwordEncoder.matches(password, account.getPasswordHash())) throw invalidCredentials();
        if (!account.isEmailConfirmed()) throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_CONFIRMED", "Confirme seu e-mail antes de entrar.");
        return issueSession(account);
    }

    @Transactional
    public SessionTokens refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) throw invalidCredentials();
        String hash = tokenService.hashRefreshToken(refreshToken);
        RefreshToken stored = refreshTokenRepository.findForUpdateByTokenHash(hash)
                .orElseThrow(this::invalidCredentials);
        Instant now = Instant.now();
        if (!stored.isUsableAt(now)) throw invalidCredentials();
        stored.revoke(now);
        return issueSession(stored.getAccount());
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) return;
        refreshTokenRepository.findForUpdateByTokenHash(tokenService.hashRefreshToken(refreshToken))
                .ifPresent(token -> token.revoke(Instant.now()));
    }

    @Transactional
    public void changePassword(UUID accountId, String currentPassword, String newPassword) {
        UserAccount account = accountRepository.findById(accountId).orElseThrow(this::unauthorized);
        validatePassword(newPassword);
        if (!passwordEncoder.matches(currentPassword, account.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
        }
        account.changePassword(passwordEncoder.encode(newPassword));
        refreshTokenRepository.revokeAllActiveForAccount(accountId);
    }

    private SessionTokens issueSession(UserAccount account) {
        IssuedAccessToken accessToken = tokenService.issueAccessToken(account.getId());
        String refreshValue = tokenService.newRefreshToken();
        refreshTokenRepository.save(new RefreshToken(UUID.randomUUID(), account,
                tokenService.hashRefreshToken(refreshValue), tokenService.refreshTokenExpiry()));
        return new SessionTokens(accessToken.value(), accessToken.expiresAt(), refreshValue);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeTimezone(String timezone) {
        try {
            return profilePolicy.timezoneForRegistration(timezone);
        } catch (AccountProfileViolation violation) {
            throw AccountProfileErrors.toApiException(violation);
        }
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD", "A senha deve ter pelo menos 12 caracteres e no máximo 72 bytes UTF-8.");
        }
    }

    private ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
    }

    private ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
    }

    public record SessionTokens(String accessToken, Instant accessTokenExpiresAt, String refreshToken) { }
}
