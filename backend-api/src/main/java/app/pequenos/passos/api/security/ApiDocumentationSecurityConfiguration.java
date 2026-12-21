package app.pequenos.passos.api.security;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The OpenAPI contract and Swagger UI are visible only to administrators: accounts whose e-mail is listed in
 * {@code security.admin-emails} and is confirmed. The browser asks for the account's e-mail and password with
 * HTTP Basic; the rest of the API keeps using Bearer tokens only.
 */
@Configuration
public class ApiDocumentationSecurityConfiguration {
    static final String DOCS_ADMIN_ROLE = "DOCS_ADMIN";

    @Bean
    @Order(1)
    SecurityFilterChain apiDocumentationFilterChain(HttpSecurity http, UserAccountRepository accountRepository,
            PasswordEncoder passwordEncoder, @Value("${security.admin-emails:}") String configuredAdminEmails)
            throws Exception {
        Set<String> adminEmails = Arrays.stream(configuredAdminEmails.split(","))
                .map(email -> email.trim().toLowerCase(Locale.ROOT))
                .filter(email -> !email.isEmpty())
                .collect(Collectors.toUnmodifiableSet());

        // Unknown e-mails still cost one hash check (DaoAuthenticationProvider), so timing does not reveal accounts.
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(
                documentationUsers(accountRepository, adminEmails));
        provider.setPasswordEncoder(passwordEncoder);

        return http
                .securityMatcher("/api/v1/docs", "/api/v1/docs/**", "/api/v1/swagger-ui/**",
                        "/api/v1/api-docs", "/api/v1/api-docs/**")
                .authenticationManager(new ProviderManager(provider))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(basic -> basic.realmName("Pequenos Passos - API docs"))
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole(DOCS_ADMIN_ROLE))
                .build();
    }

    private static UserDetailsService documentationUsers(UserAccountRepository accountRepository, Set<String> adminEmails) {
        return username -> {
            String email = username.trim().toLowerCase(Locale.ROOT);
            UserAccount account = accountRepository.findByEmail(email)
                    .orElseThrow(() -> new UsernameNotFoundException("Credenciais inválidas."));
            // A confirmed e-mail is required: otherwise anyone could register an admin's address before its owner.
            boolean admin = account.isEmailConfirmed() && adminEmails.contains(email);
            return User.withUsername(email)
                    .password(account.getPasswordHash())
                    .authorities(admin ? List.of(new SimpleGrantedAuthority("ROLE_" + DOCS_ADMIN_ROLE)) : List.of())
                    .build();
        };
    }
}
