package app.pequenos.passos.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.auth.TermsOfUse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestPropertySource(properties = {
        "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "security.admin-emails= Docs-Admin@Example.com , pending-admin@example.com"})
class ApiDocumentationIntegrationTests {
    private static final String PASSWORD = "SufficientPass123";

    @Autowired MockMvc mockMvc;
    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;

    @BeforeAll
    void createAccounts() {
        if (accountRepository.existsByEmail("docs-admin@example.com")) return;
        authService.register("docs-admin@example.com", PASSWORD, null, null);
        authService.register("docs-user@example.com", PASSWORD, null, null);
        authService.registerPending("pending-admin@example.com", PASSWORD, null, null, TermsOfUse.CURRENT_VERSION);
    }

    @Test
    void adminSeesSwaggerUiAndOpenApiContract() throws Exception {
        String uiPage = mockMvc.perform(get("/api/v1/docs").header("Authorization", basic("docs-admin@example.com", PASSWORD)))
                .andExpect(status().isFound())
                .andReturn().getResponse().getRedirectedUrl();

        mockMvc.perform(get(uiPage).header("Authorization", basic("docs-admin@example.com", PASSWORD)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/api-docs").header("Authorization", basic("DOCS-ADMIN@example.com", PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void contractUsesTheServerOfThePageBehindHttpsProxies() throws Exception {
        // An absolute http:// URL would make "Try it out" fail as mixed content behind the HTTPS proxy.
        mockMvc.perform(get("/api/v1/api-docs").header("Authorization", basic("docs-admin@example.com", PASSWORD)))
                .andExpect(jsonPath("$.servers[0].url").value("/"));
    }

    @Test
    void documentationWithoutCredentialsAsksForLogin() throws Exception {
        for (String path : new String[] {"/api/v1/docs", "/api/v1/swagger-ui/index.html", "/api/v1/api-docs"}) {
            mockMvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.startsWith("Basic")));
        }
    }

    @Test
    void wrongPasswordOrUnknownEmailIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/api-docs").header("Authorization", basic("docs-admin@example.com", "WrongPassword123")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/api-docs").header("Authorization", basic("nobody@example.com", PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void regularAccountIsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/api-docs").header("Authorization", basic("docs-user@example.com", PASSWORD)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/swagger-ui/index.html").header("Authorization", basic("docs-user@example.com", PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminWithUnconfirmedEmailIsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/api-docs").header("Authorization", basic("pending-admin@example.com", PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void bearerTokenDoesNotOpenTheDocumentation() throws Exception {
        String token = authService.login("docs-admin@example.com", PASSWORD).accessToken();
        mockMvc.perform(get("/api/v1/api-docs").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void basicCredentialsDoNotOpenTheRestOfTheApi() throws Exception {
        mockMvc.perform(get("/api/v1/me").header("Authorization", basic("docs-admin@example.com", PASSWORD)))
                .andExpect(status().isUnauthorized());
        String token = authService.login("docs-admin@example.com", PASSWORD).accessToken();
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"email\":\"docs-admin@example.com\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
    }

    private static String basic(String email, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((email + ":" + password).getBytes(StandardCharsets.UTF_8));
    }
}
