package app.pequenos.passos.api.auth;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.security.AccessTokenService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserAccountRepository accountRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService tokenService;
    private final PasswordResetEmailSender emailSender;
    private final String webBaseUrl;

    public PasswordResetService(UserAccountRepository accountRepository, PasswordResetTokenRepository resetTokenRepository,
            RefreshTokenRepository refreshTokenRepository, PasswordEncoder passwordEncoder, AccessTokenService tokenService,
            PasswordResetEmailSender emailSender, @Value("${app.web-base-url:http://localhost:4200}") String webBaseUrl) {
        this.accountRepository = accountRepository; this.resetTokenRepository = resetTokenRepository;
        this.refreshTokenRepository = refreshTokenRepository; this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService; this.emailSender = emailSender; this.webBaseUrl = webBaseUrl.replaceAll("/$", "");
    }

    @Transactional
    public void request(String email) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        accountRepository.findByEmail(normalized).ifPresent(account -> {
            String rawToken = newResetToken();
            resetTokenRepository.save(new PasswordResetToken(UUID.randomUUID(), account, hash(rawToken), Instant.now().plusSeconds(1800)));
            String url = webBaseUrl + "/redefinir-senha?token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
            try { emailSender.send(account.getEmail(), rawToken, url); }
            catch (RuntimeException ignored) { /* Keep the response indistinguishable when mail delivery is unavailable. */ }
        });
    }

    @Transactional
    public void confirm(String rawToken, String newPassword) {
        validatePassword(newPassword);
        if (rawToken == null || rawToken.isBlank()) throw invalidToken();
        PasswordResetToken token = resetTokenRepository.findForUpdateByTokenHash(hash(rawToken)).orElseThrow(this::invalidToken);
        Instant now = Instant.now();
        if (!token.isUsableAt(now)) throw invalidToken();
        UserAccount account = accountRepository.findByIdForUpdate(token.getAccount().getId()).orElseThrow(this::invalidToken);
        token.markUsed(now);
        account.changePassword(passwordEncoder.encode(newPassword));
        refreshTokenRepository.revokeAllActiveForAccount(account.getId());
    }

    private String newResetToken() {
        byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes); return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    private String hash(String token) {
        try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception exception) { throw new IllegalStateException("SHA-256 indisponível.", exception); }
    }
    private void validatePassword(String password) {
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD", "A senha deve ter pelo menos 12 caracteres e no máximo 72 bytes UTF-8.");
    }
    private ApiException invalidToken() { return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD_RESET_TOKEN", "O token de redefinição é inválido ou expirou."); }
}
