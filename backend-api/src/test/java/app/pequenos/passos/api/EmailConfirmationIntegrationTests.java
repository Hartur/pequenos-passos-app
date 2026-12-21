package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.mockito.ArgumentCaptor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = { "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "management.health.mail.enabled=false" })
class EmailConfirmationIntegrationTests {
    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockitoBean JavaMailSender mailSender;

    @Test
    void registrationRequiresSingleUseEmailConfirmationBeforeLogin() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType("application/json")
                        .content("{\"email\":\"confirmation@example.com\",\"password\":\"SufficientPass123\",\"displayName\":\"Pessoa\",\"timezone\":\"UTC\",\"clientType\":\"WEB\",\"acceptedTermsVersion\":\"2026-12-21\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"email\":\"confirmation@example.com\",\"password\":\"SufficientPass123\",\"clientType\":\"WEB\"}"))
                .andExpect(status().isForbidden());

        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(message.capture());
        String body = message.getValue().getText();
        String code = codeFrom(body);
        assertThat(body).contains("http://localhost:4200/confirmar-email?email=confirmation%40example.com&code=" + code);

        confirm("Confirmation@Example.com", code).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"email\":\"confirmation@example.com\",\"password\":\"SufficientPass123\",\"clientType\":\"WEB\"}"))
                .andExpect(status().isOk());
        expectInvalidCode(confirm("confirmation@example.com", code));
    }

    @Test
    void resendIssuesNewCodeAndInvalidatesEarlierOnes() throws Exception {
        register("resend@example.com");
        String firstCode = sentCode();
        clearInvocations(mailSender);

        passResendWait("resend@example.com");
        mockMvc.perform(post("/api/v1/auth/email-confirmations").contentType("application/json")
                        .content("{\"email\":\"Resend@Example.com\"}"))
                .andExpect(status().isNoContent());
        String secondCode = sentCode();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM app.email_confirmation_token WHERE account_id = ? AND used_at IS NULL",
                Integer.class, accountId("resend@example.com"))).isEqualTo(1);
        // A new code can repeat the old value by chance; only then is the old value still accepted.
        if (!secondCode.equals(firstCode)) expectInvalidCode(confirm("resend@example.com", firstCode));
        confirm("resend@example.com", secondCode).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"email\":\"resend@example.com\",\"password\":\"SufficientPass123\",\"clientType\":\"WEB\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void resendOnlySendsAfterThirtySecondsThenOneMinute() throws Exception {
        register("cooldown@example.com");

        resend("cooldown@example.com");
        assertThat(codesIssued("cooldown@example.com")).isEqualTo(1);

        ageCodes("cooldown@example.com", "31 seconds");
        resend("cooldown@example.com");
        assertThat(codesIssued("cooldown@example.com")).isEqualTo(2);

        ageCodes("cooldown@example.com", "31 seconds");
        resend("cooldown@example.com");
        assertThat(codesIssued("cooldown@example.com")).isEqualTo(2);

        ageCodes("cooldown@example.com", "30 seconds");
        resend("cooldown@example.com");
        assertThat(codesIssued("cooldown@example.com")).isEqualTo(3);
    }

    @Test
    void resendForUnknownOrConfirmedEmailReturnsNoContentWithoutSendingMail() throws Exception {
        register("already-confirmed@example.com");
        confirm("already-confirmed@example.com", sentCode()).andExpect(status().isNoContent());
        clearInvocations(mailSender);

        mockMvc.perform(post("/api/v1/auth/email-confirmations").contentType("application/json")
                        .content("{\"email\":\"already-confirmed@example.com\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/email-confirmations").contentType("application/json")
                        .content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isNoContent());
        // Sending is asynchronous: keep watching for a while so a late send would still fail the test.
        verify(mailSender, after(1000).never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void mailFailureAfterCommitDoesNotFailRegistrationAndResendRecovers() throws Exception {
        doThrow(new MailSendException("smtp down")).when(mailSender).send(any(SimpleMailMessage.class));
        register("mail-down@example.com");
        verify(mailSender, timeout(5000)).send(any(SimpleMailMessage.class));

        doThrow(new RuntimeException()).doNothing().when(mailSender).send(any(SimpleMailMessage.class));
        clearInvocations(mailSender);
        passResendWait("mail-down@example.com");
        mockMvc.perform(post("/api/v1/auth/email-confirmations").contentType("application/json")
                        .content("{\"email\":\"mail-down@example.com\"}"))
                .andExpect(status().isNoContent());
        verify(mailSender, timeout(5000)).send(any(SimpleMailMessage.class));
        passResendWait("mail-down@example.com");
        mockMvc.perform(post("/api/v1/auth/email-confirmations").contentType("application/json")
                        .content("{\"email\":\"mail-down@example.com\"}"))
                .andExpect(status().isNoContent());

        ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000).times(2)).send(messages.capture());
        confirm("mail-down@example.com", codeFrom(messages.getAllValues().get(1).getText())).andExpect(status().isNoContent());
    }

    @Test
    void wrongCodeIsRejectedAndCountedEvenThoughTheResponseIsAnError() throws Exception {
        register("wrong-code@example.com");
        String code = sentCode();

        expectInvalidCode(confirm("wrong-code@example.com", otherCode(code)));
        assertThat(failedAttempts("wrong-code@example.com")).isEqualTo(1);
        confirm("wrong-code@example.com", code).andExpect(status().isNoContent());
    }

    @Test
    void fifthWrongAttemptInvalidatesTheCode() throws Exception {
        register("five-wrong@example.com");
        String code = sentCode();

        for (int attempt = 1; attempt <= 5; attempt++) {
            expectInvalidCode(confirm("five-wrong@example.com", otherCode(code)));
            assertThat(failedAttempts("five-wrong@example.com")).isEqualTo(attempt);
        }
        expectInvalidCode(confirm("five-wrong@example.com", code));
        loginStatus("five-wrong@example.com").andExpect(status().isForbidden());

        clearInvocations(mailSender);
        passResendWait("five-wrong@example.com");
        mockMvc.perform(post("/api/v1/auth/email-confirmations").contentType("application/json")
                        .content("{\"email\":\"five-wrong@example.com\"}"))
                .andExpect(status().isNoContent());
        confirm("five-wrong@example.com", sentCode()).andExpect(status().isNoContent());
    }

    @Test
    void expiredCodeIsRejected() throws Exception {
        register("expired-code@example.com");
        String code = sentCode();
        jdbcTemplate.update("UPDATE app.email_confirmation_token SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE account_id = ?",
                accountId("expired-code@example.com"));

        expectInvalidCode(confirm("expired-code@example.com", code));
    }

    @Test
    void codeOnlyWorksWithTheEmailOfItsAccountAndKeepsLeadingZeros() throws Exception {
        register("first-owner@example.com");
        sentCode();
        clearInvocations(mailSender);
        register("second-owner@example.com");
        sentCode();
        plantCode("first-owner@example.com", "00123");
        plantCode("second-owner@example.com", "00123");

        expectInvalidCode(confirm("missing-owner@example.com", "00123"));
        confirm("first-owner@example.com", "00123").andExpect(status().isNoContent());
        loginStatus("second-owner@example.com").andExpect(status().isForbidden());
        confirm("second-owner@example.com", "00123").andExpect(status().isNoContent());
        expectInvalidCode(confirm("second-owner@example.com", "00123"));
    }

    @Test
    void resendStopsIssuingCodesAfterFivePerHourAndKeepsTheCurrentCodeValid() throws Exception {
        register("hourly@example.com");
        for (int i = 0; i < 4; i++) {
            passResendWait("hourly@example.com");
            resend("hourly@example.com");
        }
        assertThat(codesIssued("hourly@example.com")).isEqualTo(5);
        plantCode("hourly@example.com", "24680");

        passResendWait("hourly@example.com");
        resend("hourly@example.com");

        assertThat(codesIssued("hourly@example.com")).isEqualTo(5);
        confirm("hourly@example.com", "24680").andExpect(status().isNoContent());
    }

    @Test
    void resendStopsIssuingCodesAfterTenPerDay() throws Exception {
        register("daily@example.com");
        insertPastCodes("daily@example.com", 9, "2 hours");

        passResendWait("daily@example.com");
        resend("daily@example.com");

        assertThat(codesIssued("daily@example.com")).isEqualTo(10);
    }

    @Test
    void codesOlderThanADayDoNotCountTowardsTheLimit() throws Exception {
        register("old-codes@example.com");
        insertPastCodes("old-codes@example.com", 10, "25 hours");

        passResendWait("old-codes@example.com");
        resend("old-codes@example.com");

        assertThat(codesIssued("old-codes@example.com")).isEqualTo(12);
    }

    /** Moves the account's codes to the past, as if the longest resend wait had gone by. */
    private void passResendWait(String email) {
        ageCodes(email, "11 minutes");
    }

    private void ageCodes(String email, String age) {
        jdbcTemplate.update("UPDATE app.email_confirmation_token SET created_at = created_at - CAST(? AS INTERVAL) WHERE account_id = ?",
                age, accountId(email));
    }

    private void resend(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/email-confirmations").contentType("application/json")
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isNoContent());
    }

    private int codesIssued(String email) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM app.email_confirmation_token WHERE account_id = ?",
                Integer.class, accountId(email));
    }

    private void insertPastCodes(String email, int count, String age) {
        for (int i = 0; i < count; i++) {
            jdbcTemplate.update("INSERT INTO app.email_confirmation_token (id, account_id, token_hash, expires_at, used_at, created_at) "
                    + "VALUES (gen_random_uuid(), ?, 'old', CURRENT_TIMESTAMP - CAST(? AS INTERVAL), CURRENT_TIMESTAMP - CAST(? AS INTERVAL), "
                    + "CURRENT_TIMESTAMP - CAST(? AS INTERVAL))", accountId(email), age, age, age);
        }
    }

    private void plantCode(String email, String code) {
        jdbcTemplate.update("UPDATE app.email_confirmation_token SET token_hash = encode(sha256(convert_to(id::text || ':' || ?, 'UTF8')), 'hex') "
                + "WHERE account_id = ? AND used_at IS NULL", code, accountId(email));
    }

    private java.util.UUID accountId(String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM app.user_account WHERE email = ?", java.util.UUID.class, email);
    }

    private int failedAttempts(String email) {
        return jdbcTemplate.queryForObject("SELECT failed_attempts FROM app.email_confirmation_token WHERE account_id = ? "
                + "ORDER BY created_at DESC LIMIT 1", Integer.class, accountId(email));
    }

    private static String otherCode(String code) { return String.format("%05d", (Integer.parseInt(code) + 1) % 100_000); }

    private org.springframework.test.web.servlet.ResultActions loginStatus(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"password\":\"SufficientPass123\",\"clientType\":\"WEB\"}"));
    }

    private static void expectInvalidCode(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EMAIL_CONFIRMATION_CODE"))
                .andExpect(jsonPath("$.detail").value("O código de confirmação é inválido ou expirou."));
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType("application/json")
                        .content("{\"email\":\"" + email + "\",\"password\":\"SufficientPass123\",\"displayName\":\"Pessoa\",\"timezone\":\"UTC\",\"clientType\":\"WEB\",\"acceptedTermsVersion\":\"2026-12-21\"}"))
                .andExpect(status().isCreated());
    }

    private String sentCode() {
        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(message.capture());
        return codeFrom(message.getValue().getText());
    }

    private static String codeFrom(String body) {
        var matcher = Pattern.compile("Seu código de confirmação: (\\d{5})").matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private org.springframework.test.web.servlet.ResultActions confirm(String email, String code) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/email-confirmations/confirm").contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}"));
    }
}
