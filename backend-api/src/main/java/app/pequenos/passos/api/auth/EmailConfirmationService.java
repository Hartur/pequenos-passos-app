package app.pequenos.passos.api.auth;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.error.ApiException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailConfirmationService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserAccountRepository accountRepository;
    private final EmailConfirmationTokenRepository tokenRepository;
    private final EmailConfirmationEmailSender emailSender;
    private final String webBaseUrl;

    public EmailConfirmationService(UserAccountRepository accountRepository, EmailConfirmationTokenRepository tokenRepository,
            EmailConfirmationEmailSender emailSender, @Value("${app.web-base-url:http://localhost:4200}") String webBaseUrl) {
        this.accountRepository = accountRepository; this.tokenRepository = tokenRepository;
        this.emailSender = emailSender; this.webBaseUrl = webBaseUrl.replaceAll("/$", "");
    }

    @Transactional
    public void sendConfirmation(UserAccount account) {
        String rawToken = newToken();
        tokenRepository.save(new EmailConfirmationToken(UUID.randomUUID(), account, hash(rawToken), Instant.now().plusSeconds(1800)));
        String url = webBaseUrl + "/confirmar-email?token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        emailSender.send(account.getEmail(), rawToken, url);
    }

    @Transactional
    public void confirm(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) throw invalidToken();
        EmailConfirmationToken token = tokenRepository.findForUpdateByTokenHash(hash(rawToken)).orElseThrow(this::invalidToken);
        Instant now = Instant.now();
        if (!token.isUsableAt(now)) throw invalidToken();
        UserAccount account = accountRepository.findByIdForUpdate(token.getAccount().getId()).orElseThrow(this::invalidToken);
        token.markUsed(now);
        account.confirmEmail();
    }

    private String newToken() { byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes); return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    private String hash(String token) {
        try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception exception) { throw new IllegalStateException("SHA-256 indisponível.", exception); }
    }
    private ApiException invalidToken() { return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL_CONFIRMATION_TOKEN", "O token de confirmação é inválido ou expirou."); }
}
