package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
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
    @MockitoBean JavaMailSender mailSender;

    @Test
    void registrationRequiresSingleUseEmailConfirmationBeforeLogin() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType("application/json")
                        .content("{\"email\":\"confirmation@example.com\",\"password\":\"SufficientPass123\",\"displayName\":\"Pessoa\",\"timezone\":\"UTC\",\"clientType\":\"WEB\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"email\":\"confirmation@example.com\",\"password\":\"SufficientPass123\",\"clientType\":\"WEB\"}"))
                .andExpect(status().isForbidden());

        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        String body = message.getValue().getText();
        var matcher = Pattern.compile("Use este token para confirmar seu e-mail: ([A-Za-z0-9_-]+)").matcher(body);
        assertThat(matcher.find()).isTrue();
        String token = matcher.group(1);
        assertThat(body).contains("http://localhost:4200/confirmar-email?token=" + token);

        mockMvc.perform(post("/api/v1/auth/email-confirmations/confirm").contentType("application/json")
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"email\":\"confirmation@example.com\",\"password\":\"SufficientPass123\",\"clientType\":\"WEB\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/email-confirmations/confirm").contentType("application/json")
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isBadRequest());
    }
}
