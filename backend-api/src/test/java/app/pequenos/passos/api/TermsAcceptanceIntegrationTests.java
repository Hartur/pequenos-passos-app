package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.TermsOfUse;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = { "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "management.health.mail.enabled=false" })
class TermsAcceptanceIntegrationTests {
    @Autowired MockMvc mockMvc;
    @Autowired UserAccountRepository accountRepository;
    @MockitoBean JavaMailSender mailSender;

    @Test
    void registrationWithoutAcceptedTermsIsRejectedAndCreatesNoAccount() throws Exception {
        expectTermsNotAccepted(register("terms-missing@example.com", null));
        expectTermsNotAccepted(register("terms-blank@example.com", "\"  \""));

        assertThat(accountRepository.existsByEmail("terms-missing@example.com")).isFalse();
        assertThat(accountRepository.existsByEmail("terms-blank@example.com")).isFalse();
    }

    @Test
    void registrationWithAnotherTermsVersionIsRejected() throws Exception {
        expectTermsNotAccepted(register("terms-old@example.com", "\"2020-01-01\""));

        assertThat(accountRepository.existsByEmail("terms-old@example.com")).isFalse();
    }

    @Test
    void registrationWithTheCurrentTermsVersionRecordsVersionAndAcceptanceTime() throws Exception {
        Instant before = Instant.now();

        register("terms-accepted@example.com", "\"" + TermsOfUse.CURRENT_VERSION + "\"")
                .andExpect(status().isCreated());

        var account = accountRepository.findByEmail("terms-accepted@example.com").orElseThrow();
        assertThat(account.getTermsVersion()).isEqualTo("2026-12-21");
        assertThat(account.getTermsAcceptedAt()).isBetween(before.minus(Duration.ofSeconds(1)),
                Instant.now().plus(Duration.ofSeconds(1)));
    }

    private ResultActions register(String email, String termsJsonValue) throws Exception {
        String terms = termsJsonValue == null ? "" : ",\"acceptedTermsVersion\":" + termsJsonValue;
        return mockMvc.perform(post("/api/v1/auth/register").contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"password\":\"SufficientPass123\",\"timezone\":\"UTC\"" + terms + "}"));
    }

    private static void expectTermsNotAccepted(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TERMS_NOT_ACCEPTED"))
                .andExpect(jsonPath("$.detail").value("Aceite os Termos de Uso e a Política de Privacidade para criar a conta."));
    }
}
