package app.pequenos.passos.api.auth;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.security.AccessTokenService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetService {
    private final UserAccountRepository accountRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService tokenService;
    private final ApplicationEventPublisher events;
    private final String webBaseUrl;

    public PasswordResetService(UserAccountRepository accountRepository, PasswordResetTokenRepository resetTokenRepository,
            RefreshTokenRepository refreshTokenRepository, PasswordEncoder passwordEncoder, AccessTokenService tokenService,
            ApplicationEventPublisher events, @Value("${app.web-base-url:http://localhost:4200}") String webBaseUrl) {
        this.accountRepository = accountRepository; this.resetTokenRepository = resetTokenRepository;
        this.refreshTokenRepository = refreshTokenRepository; this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService; this.events = events; this.webBaseUrl = webBaseUrl.replaceAll("/$", "");
    }

    /**
     * Issues a new code and invalidates earlier unused ones. The email is sent after commit and off the request thread,
     * so the response time does not depend on sending the email.
     */
    @Transactional
    public void request(String email) {
        accountRepository.findByEmail(normalize(email))
                .flatMap(account -> accountRepository.findByIdForUpdate(account.getId()))
                .filter(this::canIssueCode)
                .ifPresent(account -> {
                    Instant now = Instant.now();
                    resetTokenRepository.invalidateUnusedForAccount(account.getId(), now);
                    String code = VerificationCodes.generate();
                    UUID id = UUID.randomUUID();
                    resetTokenRepository.save(new PasswordResetToken(id, account, VerificationCodes.hash(id, code),
                            now.plusSeconds(VerificationCodes.VALIDITY_SECONDS)));
                    String url = webBaseUrl + "/redefinir-senha?email=" + URLEncoder.encode(account.getEmail(), StandardCharsets.UTF_8)
                            + "&code=" + code;
                    events.publishEvent(new PasswordResetRequested(account.getEmail(), code, url));
                });
    }

    /**
     * Changes the password when the code matches the account's latest unused code. A wrong code counts as a failed
     * attempt, and the count must survive the error response, so the invalid-code exception does not roll the transaction
     * back. The password is validated first so an invalid password never uses up an attempt, and no {@link ApiException}
     * may be thrown after the success path has written anything.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void confirm(String email, String code, String newPassword) {
        validatePassword(newPassword);
        if (email == null || code == null) throw invalidCode();
        UserAccount account = accountRepository.findByEmail(normalize(email))
                .flatMap(found -> accountRepository.findByIdForUpdate(found.getId()))
                .orElseThrow(this::invalidCode);
        PasswordResetToken token = resetTokenRepository.findFirstByAccountIdAndUsedAtIsNullOrderByCreatedAtDesc(account.getId())
                .orElseThrow(this::invalidCode);
        Instant now = Instant.now();
        if (!token.isUsableAt(now)) throw invalidCode();
        if (!VerificationCodes.matches(token.getId(), code, token.getTokenHash())) {
            token.registerFailedAttempt(now);
            throw invalidCode();
        }
        token.markUsed(now);
        account.changePassword(passwordEncoder.encode(newPassword));
        refreshTokenRepository.revokeAllActiveForAccount(account.getId());
    }

    /** Before the resend wait or over the limit the request still answers 204 but sends nothing, and the current code stays valid. */
    private boolean canIssueCode(UserAccount account) {
        Instant now = Instant.now();
        var latest = resetTokenRepository.findTop4ByAccountIdOrderByCreatedAtDesc(account.getId()).stream()
                .map(PasswordResetToken::getCreatedAt).toList();
        return VerificationCodes.resendAllowed(latest, now) && VerificationCodes.canIssue(
                resetTokenRepository.countByAccountIdAndCreatedAtAfter(account.getId(), now.minusSeconds(3600)),
                resetTokenRepository.countByAccountIdAndCreatedAtAfter(account.getId(), now.minusSeconds(86_400)));
    }

    private static String normalize(String email) { return email.trim().toLowerCase(Locale.ROOT); }
    private void validatePassword(String password) {
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD", "A senha deve ter pelo menos 12 caracteres e no máximo 72 bytes UTF-8.");
    }
    private ApiException invalidCode() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD_RESET_CODE", "O código de redefinição é inválido ou expirou.");
    }
}
