package app.pequenos.passos.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.habit.HabitService;
import app.pequenos.passos.api.habitlog.HabitLogService;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Shared plumbing of the sync integration tests: accounts, bearer calls and JSON reading. */
abstract class SyncTestSupport {
    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;
    @Autowired HabitService habitService;
    @Autowired HabitLogService logService;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mockMvc;

    record Account(UUID id, String token) { }

    Account createAccount() {
        String email = UUID.randomUUID() + "@example.com";
        var session = authService.register(email, "SufficientPass123", null, "UTC");
        return new Account(accountRepository.findByEmail(email).orElseThrow().getId(), session.accessToken());
    }

    void upgrade(Account account) {
        jdbc.update("update app.user_account set plan = 'PREMIUM' where id = ?", account.id());
    }

    ResultActions getChanges(Account account, String query) throws Exception {
        return mockMvc.perform(get("/api/v1/sync/changes" + query)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + account.token()));
    }

    String getChangesBody(Account account, String query) throws Exception {
        return getChanges(account, query).andReturn().getResponse().getContentAsString();
    }

    ResultActions postChanges(Account account, String json) throws Exception {
        return mockMvc.perform(post("/api/v1/sync/changes").header(HttpHeaders.AUTHORIZATION, "Bearer " + account.token())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    String postChangesBody(Account account, String json) throws Exception {
        return postChanges(account, json).andReturn().getResponse().getContentAsString();
    }

    static <T> T read(String json, String path) {
        return JsonPath.read(json, path);
    }
}
