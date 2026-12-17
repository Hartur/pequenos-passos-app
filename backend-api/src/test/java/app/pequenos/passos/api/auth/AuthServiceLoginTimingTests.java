package app.pequenos.passos.api.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.security.AccessTokenService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceLoginTimingTests {
    @Test
    void loginForUnknownEmailStillChecksThePasswordAgainstABcryptHash() {
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findByEmail("missing@example.com")).thenReturn(Optional.empty());
        PasswordEncoder encoder = spy(new BCryptPasswordEncoder(4));
        AuthService service = new AuthService(accounts, mock(RefreshTokenRepository.class), encoder,
                mock(AccessTokenService.class), mock(EmailConfirmationService.class));

        assertThatThrownBy(() -> service.login(" Missing@Example.com ", "SufficientPass123"))
                .isInstanceOf(ApiException.class).hasMessageContaining("credenciais");

        verify(encoder).matches(eq("SufficientPass123"), org.mockito.ArgumentMatchers.argThat(
                (String hash) -> hash != null && hash.startsWith("$2")));
        verify(encoder).encode(anyString());
    }
}
