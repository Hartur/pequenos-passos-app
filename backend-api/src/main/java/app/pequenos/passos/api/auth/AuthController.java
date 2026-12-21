package app.pequenos.passos.api.auth;

import app.pequenos.passos.api.error.ApiException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService authService;
    private final PasswordResetService passwordResetService;
    private final EmailConfirmationService emailConfirmationService;
    private final boolean secureCookies;

    public AuthController(AuthService authService, PasswordResetService passwordResetService,
            EmailConfirmationService emailConfirmationService,
            @Value("${security.cookies.secure:true}") boolean secureCookies) {
        this.authService = authService;
        this.passwordResetService = passwordResetService;
        this.emailConfirmationService = emailConfirmationService;
        this.secureCookies = secureCookies;
    }

    @PostMapping("/password-resets")
    public ResponseEntity<Void> requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        passwordResetService.request(request.email());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password-resets/confirm")
    public ResponseEntity<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmation request) {
        passwordResetService.confirm(request.email(), request.code(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/email-confirmations")
    public ResponseEntity<Void> resendEmailConfirmation(@Valid @RequestBody EmailConfirmationResendRequest request) {
        emailConfirmationService.resend(request.email());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/email-confirmations/confirm")
    public ResponseEntity<Void> confirmEmail(@Valid @RequestBody EmailConfirmationRequest request) {
        emailConfirmationService.confirm(request.email(), request.code());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/register")
    public ResponseEntity<Void> register(@Valid @RequestBody RegisterRequest request) {
        authService.registerPending(request.email(), request.password(), request.displayName(), request.timezone(),
                request.acceptedTermsVersion());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/login")
    public ResponseEntity<SessionResponse> login(@Valid @RequestBody LoginRequest request,
            @RequestHeader(name = "Origin", required = false) String origin,
            HttpServletResponse response) {
        AuthService.SessionTokens tokens = authService.login(request.email(), request.password());
        return sessionResponse(resolveClientType(request.clientType(), origin), tokens, response, HttpStatus.OK);
    }

    @PostMapping("/refresh")
    public ResponseEntity<SessionResponse> refresh(@Valid @RequestBody(required = false) RefreshRequest request,
            @CookieValue(name = "refresh_token", required = false) String refreshCookie,
            HttpServletResponse response,
            @RequestHeader(name = "X-Refresh-Request", required = false) String refreshRequestHeader) {
        boolean browser = refreshCookie != null;
        if (browser && !"true".equals(refreshRequestHeader)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "CSRF_VALIDATION_FAILED", "A solicitação de renovação não pôde ser validada.");
        }
        String token = browser ? refreshCookie : request == null ? null : request.refreshToken();
        AuthService.SessionTokens tokens = authService.refresh(token);
        return sessionResponse(browser ? ClientType.WEB : ClientType.ANDROID, tokens, response, HttpStatus.OK);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody(required = false) RefreshRequest request,
            @CookieValue(name = "refresh_token", required = false) String refreshCookie,
            HttpServletResponse response,
            @RequestHeader(name = "X-Refresh-Request", required = false) String refreshRequestHeader) {
        boolean browser = refreshCookie != null;
        if (browser && !"true".equals(refreshRequestHeader)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "CSRF_VALIDATION_FAILED", "A solicitação de saída não pôde ser validada.");
        }
        authService.logout(browser ? refreshCookie : request == null ? null : request.refreshToken());
        if (browser) response.addHeader(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString());
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<SessionResponse> sessionResponse(ClientType clientType, AuthService.SessionTokens tokens,
            HttpServletResponse response, HttpStatus status) {
        String responseRefreshToken = tokens.refreshToken();
        if (clientType == ClientType.WEB) {
            response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie(tokens.refreshToken()).toString());
            responseRefreshToken = null;
        }
        return ResponseEntity.status(status).body(new SessionResponse(tokens.accessToken(), tokens.accessTokenExpiresAt(), responseRefreshToken));
    }

    private ResponseCookie refreshCookie(String token) {
        return ResponseCookie.from("refresh_token", token)
                .httpOnly(true).secure(secureCookies).sameSite("Strict").path("/api/v1/auth")
                .maxAge(Duration.ofDays(30)).build();
    }

    private ResponseCookie clearRefreshCookie() {
        return ResponseCookie.from("refresh_token", "").httpOnly(true).secure(secureCookies)
                .sameSite("Strict").path("/api/v1/auth").maxAge(Duration.ZERO).build();
    }

    private ClientType resolveClientType(ClientType requestedType, String origin) {
        // Browsers supply Origin on these POSTs; never let page script opt into a body-exposed refresh token.
        return origin == null || origin.isBlank() ? requestedType : ClientType.WEB;
    }

    public enum ClientType { WEB, ANDROID }
    public record RegisterRequest(@Email @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 72) String password, @Size(max = 80) String displayName,
            @Size(max = 64) String timezone, ClientType clientType,
            @Schema(description = "Versão dos Termos de Uso e da Política de Privacidade que a pessoa aceitou. "
                    + "Deve ser a versão vigente; caso contrário, a API responde 400 com o código TERMS_NOT_ACCEPTED.",
                    example = TermsOfUse.CURRENT_VERSION, requiredMode = Schema.RequiredMode.REQUIRED)
            String acceptedTermsVersion) {
        public RegisterRequest { if (clientType == null) clientType = ClientType.WEB; }
    }
    public record LoginRequest(@Email @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 72) String password, ClientType clientType) {
        public LoginRequest { if (clientType == null) clientType = ClientType.WEB; }
    }
    public record RefreshRequest(@Size(max = 128) String refreshToken) { }
    public record PasswordResetRequest(@Email @NotBlank @Size(max = 254) String email) { }
    public record EmailConfirmationResendRequest(@Email @NotBlank @Size(max = 254) String email) { }
    public record EmailConfirmationRequest(
            @Schema(description = "E-mail da conta que recebeu o código.") @Email @NotBlank @Size(max = 254) String email,
            @Schema(description = "Código de 5 dígitos recebido por e-mail, com zeros à esquerda.", example = "01234")
            @NotBlank @Pattern(regexp = "^\\d{5}$") String code) { }
    public record PasswordResetConfirmation(
            @Schema(description = "E-mail da conta que recebeu o código.") @Email @NotBlank @Size(max = 254) String email,
            @Schema(description = "Código de 5 dígitos recebido por e-mail, com zeros à esquerda.", example = "01234")
            @NotBlank @Pattern(regexp = "^\\d{5}$") String code,
            @NotBlank @Size(min = 12, max = 72) String newPassword) { }
    public record SessionResponse(String accessToken, Instant accessTokenExpiresAt, String refreshToken) { }
}
