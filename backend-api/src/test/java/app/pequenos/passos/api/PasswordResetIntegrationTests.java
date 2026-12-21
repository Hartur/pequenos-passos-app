package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import org.springframework.test.web.servlet.ResultActions;
import java.util.UUID;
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
    void sendsCodeAndLinkThenChangesPasswordAndRevokesSessions() throws Exception {
        authService.register("reset@example.com", "SufficientPass123", null, null);
        requestReset("reset@example.com");

        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(message.capture());
        String body = message.getValue().getText();
        String code = codeFrom(body);
        assertThat(body).contains("http://localhost:4200/redefinir-senha?email=reset%40example.com&code=" + code);

        confirm("Reset@Example.com", code, "BrandNewPass456").andExpect(status().isNoContent());
        assertThat(refreshTokenRepository.findByAccountIdAndRevokedAtIsNull(accountId("reset@example.com"))).isEmpty();
        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> authService.login("reset@example.com", "SufficientPass123"));
        expectInvalidCode(confirm("reset@example.com", code, "AnotherPass789"));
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
        // Only the known account gets an email; waiting for it also keeps the async send out of later tests.
        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(message.capture());
        assertThat(message.getValue().getTo()).containsExactly("known@example.com");
    }

    @Test
    void newRequestInvalidatesEarlierUnusedResetCodes() throws Exception {
        authService.register("twice@example.com", "SufficientPass123", null, null);
        for (int i = 0; i < 2; i++) {
            passResendWait("twice@example.com");
            requestReset("twice@example.com");
            verify(mailSender, timeout(5000).times(i + 1)).send(org.mockito.ArgumentMatchers.any(SimpleMailMessage.class));
        }
        var messages = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(2)).send(messages.capture());
        String firstCode = codeFrom(messages.getAllValues().get(0).getText());
        String secondCode = codeFrom(messages.getAllValues().get(1).getText());

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM app.password_reset_token WHERE account_id = ? AND used_at IS NULL",
                Integer.class, accountId("twice@example.com"))).isEqualTo(1);
        // A new code can repeat the old value by chance; only then is the old value still accepted.
        if (!secondCode.equals(firstCode)) expectInvalidCode(confirm("twice@example.com", firstCode, "BrandNewPass456"));
        confirm("twice@example.com", secondCode, "BrandNewPass456").andExpect(status().isNoContent());
    }

    @Test
    void repeatedRequestOnlySendsAfterThirtySeconds() throws Exception {
        authService.register("reset-cooldown@example.com", "SufficientPass123", null, null);
        requestReset("reset-cooldown@example.com");

        requestReset("reset-cooldown@example.com");
        assertThat(resetCodesIssued("reset-cooldown@example.com")).isEqualTo(1);

        ageResetCodes("reset-cooldown@example.com", "31 seconds");
        requestReset("reset-cooldown@example.com");
        assertThat(resetCodesIssued("reset-cooldown@example.com")).isEqualTo(2);
    }

    @Test
    void rejectsEmailWithoutAccountWithTheSameResponse() throws Exception {
        expectInvalidCode(confirm("nobody@example.com", "12345", "AnotherPass789"));
    }

    @Test
    void rejectsMalformedCodeAsValidationFailure() throws Exception {
        confirm("nobody@example.com", "1234", "AnotherPass789").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void rejectsExpiredResetCodes() throws Exception {
        authService.register("expired@example.com", "SufficientPass123", null, null);
        String code = requestAndCaptureCode("expired@example.com");
        jdbcTemplate.update("UPDATE app.password_reset_token SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE account_id = ?",
                accountId("expired@example.com"));

        expectInvalidCode(confirm("expired@example.com", code, "BrandNewPass456"));
    }

    @Test
    void wrongCodeIsRejectedAndCountedEvenThoughTheResponseIsAnError() throws Exception {
        authService.register("wrong-reset@example.com", "SufficientPass123", null, null);
        String code = requestAndCaptureCode("wrong-reset@example.com");

        expectInvalidCode(confirm("wrong-reset@example.com", otherCode(code), "BrandNewPass456"));
        assertThat(failedAttempts("wrong-reset@example.com")).isEqualTo(1);
        // An invalid new password is refused before the code is checked, so it does not use up an attempt.
        confirm("wrong-reset@example.com", otherCode(code), "é".repeat(40)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
        assertThat(failedAttempts("wrong-reset@example.com")).isEqualTo(1);
        confirm("wrong-reset@example.com", code, "BrandNewPass456").andExpect(status().isNoContent());
    }

    @Test
    void fifthWrongAttemptInvalidatesTheCode() throws Exception {
        authService.register("five-reset@example.com", "SufficientPass123", null, null);
        String code = requestAndCaptureCode("five-reset@example.com");

        for (int attempt = 1; attempt <= 5; attempt++) {
            expectInvalidCode(confirm("five-reset@example.com", otherCode(code), "BrandNewPass456"));
            assertThat(failedAttempts("five-reset@example.com")).isEqualTo(attempt);
        }
        expectInvalidCode(confirm("five-reset@example.com", code, "BrandNewPass456"));
        authService.login("five-reset@example.com", "SufficientPass123");
    }

    @Test
    void codeOnlyWorksWithTheEmailOfItsAccountAndKeepsLeadingZeros() throws Exception {
        authService.register("reset-owner-a@example.com", "SufficientPass123", null, null);
        authService.register("reset-owner-b@example.com", "SufficientPass123", null, null);
        requestAndCaptureCode("reset-owner-a@example.com");
        org.mockito.Mockito.clearInvocations(mailSender);
        requestAndCaptureCode("reset-owner-b@example.com");
        plantCode("reset-owner-a@example.com", "00042");
        plantCode("reset-owner-b@example.com", "00042");

        expectInvalidCode(confirm("reset-owner-missing@example.com", "00042", "BrandNewPass456"));
        confirm("reset-owner-a@example.com", "00042", "BrandNewPass456").andExpect(status().isNoContent());
        authService.login("reset-owner-b@example.com", "SufficientPass123");
        confirm("reset-owner-b@example.com", "00042", "OtherNewPass789").andExpect(status().isNoContent());
        authService.login("reset-owner-a@example.com", "BrandNewPass456");
        authService.login("reset-owner-b@example.com", "OtherNewPass789");
    }

    @Test
    void requestStopsIssuingCodesAfterFivePerHourAndKeepsTheCurrentCodeValid() throws Exception {
        authService.register("reset-hourly@example.com", "SufficientPass123", null, null);
        for (int i = 0; i < 5; i++) {
            passResendWait("reset-hourly@example.com");
            requestReset("reset-hourly@example.com");
        }
        assertThat(resetCodesIssued("reset-hourly@example.com")).isEqualTo(5);
        plantCode("reset-hourly@example.com", "13579");

        passResendWait("reset-hourly@example.com");
        requestReset("reset-hourly@example.com");

        assertThat(resetCodesIssued("reset-hourly@example.com")).isEqualTo(5);
        confirm("reset-hourly@example.com", "13579", "BrandNewPass456").andExpect(status().isNoContent());
    }

    @Test
    void requestStopsIssuingCodesAfterTenPerDayButIgnoresOlderOnes() throws Exception {
        authService.register("reset-daily@example.com", "SufficientPass123", null, null);
        insertPastResetCodes("reset-daily@example.com", 5, "30 hours");
        insertPastResetCodes("reset-daily@example.com", 10, "3 hours");

        requestReset("reset-daily@example.com");

        assertThat(resetCodesIssued("reset-daily@example.com")).isEqualTo(15);
    }

    /** Moves the account's codes to the past, as if the longest resend wait had gone by. */
    private void passResendWait(String email) {
        ageResetCodes(email, "11 minutes");
    }

    private void ageResetCodes(String email, String age) {
        jdbcTemplate.update("UPDATE app.password_reset_token SET created_at = created_at - CAST(? AS INTERVAL) WHERE account_id = ?",
                age, accountId(email));
    }

    private int resetCodesIssued(String email) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM app.password_reset_token WHERE account_id = ?",
                Integer.class, accountId(email));
    }

    private void insertPastResetCodes(String email, int count, String age) {
        for (int i = 0; i < count; i++) {
            jdbcTemplate.update("INSERT INTO app.password_reset_token (id, account_id, token_hash, expires_at, used_at, created_at) "
                    + "VALUES (gen_random_uuid(), ?, 'old', CURRENT_TIMESTAMP - CAST(? AS INTERVAL), CURRENT_TIMESTAMP - CAST(? AS INTERVAL), "
                    + "CURRENT_TIMESTAMP - CAST(? AS INTERVAL))", accountId(email), age, age, age);
        }
    }

    private void requestReset(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/password-resets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isNoContent());
    }

    private String requestAndCaptureCode(String email) throws Exception {
        requestReset(email);
        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(message.capture());
        return codeFrom(message.getValue().getText());
    }

    private ResultActions confirm(String email, String code, String newPassword) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/password-resets/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"code\":\"" + code + "\",\"newPassword\":\"" + newPassword + "\"}"));
    }

    private static void expectInvalidCode(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PASSWORD_RESET_CODE"))
                .andExpect(jsonPath("$.detail").value("O código de redefinição é inválido ou expirou."));
    }

    private void plantCode(String email, String code) {
        jdbcTemplate.update("UPDATE app.password_reset_token SET token_hash = encode(sha256(convert_to(id::text || ':' || ?, 'UTF8')), 'hex') "
                + "WHERE account_id = ? AND used_at IS NULL", code, accountId(email));
    }

    private UUID accountId(String email) {
        return accountRepository.findByEmail(email).orElseThrow().getId();
    }

    private int failedAttempts(String email) {
        return jdbcTemplate.queryForObject("SELECT failed_attempts FROM app.password_reset_token WHERE account_id = ? "
                + "ORDER BY created_at DESC LIMIT 1", Integer.class, accountId(email));
    }

    private static String otherCode(String code) { return String.format("%05d", (Integer.parseInt(code) + 1) % 100_000); }

    private static String codeFrom(String body) {
        Matcher matcher = Pattern.compile("Seu código de redefinição de senha: (\\d{5})").matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }
}
