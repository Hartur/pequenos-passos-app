package app.pequenos.passos.api;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.auth.AuthService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class ApiErrorHandlingIntegrationTests {
    @Autowired AuthService authService;
    @Autowired MockMvc mockMvc;

    @Test
    void invalidBodyReturnsValidationFailedWithFieldNamesOnly() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields", containsInAnyOrder("email", "password")))
                .andExpect(content().string(not(containsString("not-an-email"))))
                .andExpect(content().string(not(containsString("short"))));
    }

    @Test
    void malformedJsonReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HTTP_400"));
    }

    @Test
    void missingRequiredQueryParameterReturnsBadRequest() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, "UTC");

        mockMvc.perform(get("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken())
                        .param("from", LocalDate.now(ZoneOffset.UTC).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HTTP_400"));
    }

    @Test
    void mistypedQueryParameterReturnsBadRequest() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, "UTC");

        mockMvc.perform(get("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken())
                        .param("from", "not-a-date")
                        .param("to", LocalDate.now(ZoneOffset.UTC).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HTTP_400"));
    }

    @Test
    void unknownAuthenticatedRouteReturnsNotFound() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, "UTC");

        mockMvc.perform(get("/api/v1/does-not-exist")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HTTP_404"));
    }

    @Test
    void unsupportedMethodReturnsMethodNotAllowed() throws Exception {
        var session = authService.register(email(), "SufficientPass123", null, "UTC");

        mockMvc.perform(post("/api/v1/reports/daily")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("HTTP_405"));
    }

    private String email() { return UUID.randomUUID() + "@example.com"; }
}
