package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.auth.RefreshTokenRepository;
import app.pequenos.passos.api.error.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.TestPropertySource;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class AuthIntegrationTests {
    @Autowired AuthService authService;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired UserAccountRepository userAccountRepository;
    @Autowired MockMvc mockMvc;

    @Test
    void refreshRotatesTokenAndRejectsThePreviousToken() {
        var first = authService.register("one@example.com", "SufficientPass123", "Pessoa", "America/Fortaleza");

        var second = authService.refresh(first.refreshToken());

        assertThat(second.accessToken()).isNotEqualTo(first.accessToken());
        assertThat(refreshTokenRepository.findByAccountIdAndRevokedAtIsNull(
                userAccountRepository.findByEmail("one@example.com").orElseThrow().getId())).hasSize(1);
        assertThrows(ApiException.class, () -> authService.refresh(first.refreshToken()));
    }

    @Test
    void changingPasswordRevokesEveryRefreshSession() {
        var tokens = authService.register("two@example.com", "SufficientPass123", null, null);
        var account = userAccountRepository.findByEmail("two@example.com").orElseThrow();

        authService.changePassword(account.getId(), "SufficientPass123", "DifferentPass456");

        assertThat(refreshTokenRepository.findByAccountIdAndRevokedAtIsNull(account.getId())).isEmpty();
        assertThrows(ApiException.class, () -> authService.refresh(tokens.refreshToken()));
        assertThat(authService.login("two@example.com", "DifferentPass456").accessToken()).isNotBlank();
    }

    @Test
    void accountDeletionRemovesTheAccountAndItsRefreshSessions() throws Exception {
        var tokens = authService.register("three@example.com", "SufficientPass123", null, null);
        var account = userAccountRepository.findByEmail("three@example.com").orElseThrow();
        var refreshId = refreshTokenRepository.findByAccountIdAndRevokedAtIsNull(account.getId()).getFirst().getId();

        mockMvc.perform(delete("/api/v1/me")
                        .header("Authorization", "Bearer " + tokens.accessToken())
                        .contentType("application/json")
                        .content("{\"password\":\"SufficientPass123\"}"))
                .andExpect(status().isNoContent());

        assertThat(userAccountRepository.existsById(account.getId())).isFalse();
        assertThat(refreshTokenRepository.existsById(refreshId)).isFalse();
    }
}
