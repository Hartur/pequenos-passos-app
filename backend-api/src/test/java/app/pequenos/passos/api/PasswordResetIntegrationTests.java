package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.auth.RefreshTokenRepository;
import app.pequenos.passos.api.account.UserAccountRepository;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = { "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "management.health.mail.enabled=false" })
class PasswordResetIntegrationTests {
    @Autowired MockMvc mockMvc;
    @Autowired AuthService authService;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired UserAccountRepository accountRepository;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockitoBean JavaMailSender mailSender;

    @Test
    void sendsTokenAndLinkThenChangesPasswordAndRevokesSessions() throws Exception {
        authService.register("reset@example.com", "SufficientPass123", null, null);

        mockMvc.perform(post("/api/v1/auth/password-resets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"reset@example.com\"}"))
                .andExpect(status().isNoContent());

        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        String body = message.getValue().getText();
        Matcher matcher = Pattern.compile("Use este token para redefinir sua senha: ([A-Za-z0-9_-]+)").matcher(body);
        assertThat(matcher.find()).isTrue();
        String token = matcher.group(1);
        assertThat(body).contains("http://localhost:4200/redefinir-senha?token=" + token);

        mockMvc.perform(post("/api/v1/auth/password-resets/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"newPassword\":\"BrandNewPass456\"}"))
                .andExpect(status().isNoContent());
        assertThat(refreshTokenRepository.findByAccountIdAndRevokedAtIsNull(
                accountRepository.findByEmail("reset@example.com").orElseThrow().getId())).isEmpty();
        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> authService.login("reset@example.com", "SufficientPass123"));
        mockMvc.perform(post("/api/v1/auth/password-resets/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"newPassword\":\"AnotherPass789\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void requestDoesNotRevealWhetherEmailExists() throws Exception {
        authService.register("known@example.com", "SufficientPass123", null, null);
        MvcResult existing = mockMvc.perform(post("/api/v1/auth/password-resets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"known@example.com\"}"))
                .andExpect(status().isNoContent()).andReturn();
        MvcResult missing = mockMvc.perform(post("/api/v1/auth/password-resets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"missing@example.com\"}"))
                .andExpect(status().isNoContent()).andReturn();
        assertThat(existing.getResponse().getStatus()).isEqualTo(missing.getResponse().getStatus());
    }

    @Test
    void rejectsUnknownResetTokens() throws Exception {
        mockMvc.perform(post("/api/v1/auth/password-resets/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"not-a-valid-reset-token\",\"newPassword\":\"AnotherPass789\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsExpiredResetTokens() throws Exception {
        authService.register("expired@example.com", "SufficientPass123", null, null);
        mockMvc.perform(post("/api/v1/auth/password-resets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"expired@example.com\"}"))
                .andExpect(status().isNoContent());
        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        Matcher matcher = Pattern.compile("Use este token para redefinir sua senha: ([A-Za-z0-9_-]+)")
                .matcher(message.getValue().getText());
        assertThat(matcher.find()).isTrue();
        String token = matcher.group(1);
        var accountId = accountRepository.findByEmail("expired@example.com").orElseThrow().getId();
        jdbcTemplate.update("UPDATE app.password_reset_token SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE account_id = ?", accountId);

        mockMvc.perform(post("/api/v1/auth/password-resets/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"newPassword\":\"BrandNewPass456\"}"))
                .andExpect(status().isBadRequest());
    }
}
