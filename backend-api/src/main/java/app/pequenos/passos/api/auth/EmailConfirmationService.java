package app.pequenos.passos.api.auth;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.error.ApiException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailConfirmationService {
    private final UserAccountRepository accountRepository;
    private final EmailConfirmationTokenRepository tokenRepository;
    private final ApplicationEventPublisher events;
    private final String webBaseUrl;

    public EmailConfirmationService(UserAccountRepository accountRepository, EmailConfirmationTokenRepository tokenRepository,
            ApplicationEventPublisher events, @Value("${app.web-base-url:http://localhost:4200}") String webBaseUrl) {
        this.accountRepository = accountRepository; this.tokenRepository = tokenRepository;
        this.events = events; this.webBaseUrl = webBaseUrl.replaceAll("/$", "");
    }

    /** Stores a new code; the email goes out only after the surrounding transaction commits. */
    @Transactional
    public void sendConfirmation(UserAccount account) {
        String code = VerificationCodes.generate();
        UUID id = UUID.randomUUID();
        tokenRepository.save(new EmailConfirmationToken(id, account, VerificationCodes.hash(id, code),
                Instant.now().plusSeconds(VerificationCodes.VALIDITY_SECONDS)));
        String url = webBaseUrl + "/confirmar-email?email=" + URLEncoder.encode(account.getEmail(), StandardCharsets.UTF_8)
                + "&code=" + code;
        events.publishEvent(new EmailConfirmationRequested(account.getEmail(), code, url));
    }

    /**
     * Issues a new code for an unconfirmed account and invalidates earlier unused ones. Does nothing for unknown or
     * already-confirmed emails, so the caller's response never reveals which emails have accounts.
     */
    @Transactional
    public void resend(String email) {
        accountRepository.findByEmail(normalize(email))
                .flatMap(account -> accountRepository.findByIdForUpdate(account.getId()))
                .filter(account -> !account.isEmailConfirmed())
                .filter(this::canIssueCode)
                .ifPresent(account -> {
                    tokenRepository.invalidateUnusedForAccount(account.getId(), Instant.now());
                    sendConfirmation(account);
                });
    }

    /**
     * Confirms the email when the code matches the account's latest unused code. A wrong code counts as a failed attempt,
     * and the count must survive the error response, so the invalid-code exception does not roll the transaction back.
     * No {@link ApiException} may be thrown after the success path has written anything.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void confirm(String email, String code) {
        if (email == null || code == null) throw invalidCode();
        UserAccount account = accountRepository.findByEmail(normalize(email))
                .flatMap(found -> accountRepository.findByIdForUpdate(found.getId()))
                .filter(found -> !found.isEmailConfirmed())
                .orElseThrow(this::invalidCode);
        EmailConfirmationToken token = tokenRepository.findFirstByAccountIdAndUsedAtIsNullOrderByCreatedAtDesc(account.getId())
                .orElseThrow(this::invalidCode);
        Instant now = Instant.now();
        if (!token.isUsableAt(now)) throw invalidCode();
        if (!VerificationCodes.matches(token.getId(), code, token.getTokenHash())) {
            token.registerFailedAttempt(now);
            throw invalidCode();
        }
        token.markUsed(now);
        account.confirmEmail();
    }

    /** Before the resend wait or over the limit the request still answers 204 but sends nothing, and the current code stays valid. */
    private boolean canIssueCode(UserAccount account) {
        Instant now = Instant.now();
        var latest = tokenRepository.findTop4ByAccountIdOrderByCreatedAtDesc(account.getId()).stream()
                .map(EmailConfirmationToken::getCreatedAt).toList();
        return VerificationCodes.resendAllowed(latest, now) && VerificationCodes.canIssue(
                tokenRepository.countByAccountIdAndCreatedAtAfter(account.getId(), now.minusSeconds(3600)),
                tokenRepository.countByAccountIdAndCreatedAtAfter(account.getId(), now.minusSeconds(86_400)));
    }

    private static String normalize(String email) { return email.trim().toLowerCase(Locale.ROOT); }
    private ApiException invalidCode() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL_CONFIRMATION_CODE", "O código de confirmação é inválido ou expirou.");
    }
}
