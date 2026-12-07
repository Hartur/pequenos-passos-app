package app.pequenos.passos.api.auth;

import app.pequenos.passos.api.error.ApiException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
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
    private final boolean secureCookies;

    public AuthController(AuthService authService, @Value("${security.cookies.secure:true}") boolean secureCookies) {
        this.authService = authService;
        this.secureCookies = secureCookies;
    }

    @PostMapping("/register")
    public ResponseEntity<SessionResponse> register(@Valid @RequestBody RegisterRequest request,
            @RequestHeader(name = "Origin", required = false) String origin,
            HttpServletResponse response) {
        AuthService.SessionTokens tokens = authService.register(request.email(), request.password(), request.displayName(), request.timezone());
        return sessionResponse(resolveClientType(request.clientType(), origin), tokens, response, HttpStatus.CREATED);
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
            @Size(max = 64) String timezone, ClientType clientType) {
        public RegisterRequest { if (clientType == null) clientType = ClientType.WEB; }
    }
    public record LoginRequest(@Email @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 72) String password, ClientType clientType) {
        public LoginRequest { if (clientType == null) clientType = ClientType.WEB; }
    }
    public record RefreshRequest(@Size(max = 128) String refreshToken) { }
    public record SessionResponse(String accessToken, Instant accessTokenExpiresAt, String refreshToken) { }
}
