package com.nisatsama.shelfsense;

import com.jayway.jsonpath.JsonPath;
import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "shelfsense.demo.enabled=true",
        "shelfsense.demo.seed-on-startup=false",
        "shelfsense.demo.token-expiration=PT45M"
})
class RecruiterDemoAuthIntegrationTests {

    @Autowired MockMvc mvc;
    @Autowired AccountRepository accountRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtDecoder jwtDecoder;

    private Account demoAccount;

    @BeforeEach
    void setUpDemoAccount() {
        demoAccount = accountRepository.findByLoginIdentifier("demo@shelfsense.local").orElseGet(() -> {
            Account account = new Account();
            account.setLoginIdentifier("demo@shelfsense.local");
            account.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString() + UUID.randomUUID()));
            account.setRole(AccountRole.USER);
            account.setEnabled(true);
            return accountRepository.saveAndFlush(account);
        });
    }

    @Test
    void demoEndpointIssuesShortLivedUserJwtWithDemoClaimAndWorksWithAuthMe() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/demo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginIdentifier\":\"admin@shelfsense.local\",\"role\":\"ADMIN\",\"demo\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresAt").exists())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(demoAccount.getPasswordHash());
        String token = JsonPath.read(body, "$.accessToken");
        Jwt decoded = jwtDecoder.decode(token);

        assertThat(decoded.getClaimAsString("iss")).isEqualTo("shelfsense");
        assertThat(decoded.getSubject()).isEqualTo("demo@shelfsense.local");
        assertThat(decoded.getClaimAsString("role")).isEqualTo("USER");
        assertThat(decoded.getClaimAsBoolean("demo")).isTrue();
        Duration ttl = Duration.between(decoded.getIssuedAt(), decoded.getExpiresAt());
        assertThat(ttl).isBetween(Duration.ofMinutes(30), Duration.ofMinutes(60));

        mvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginIdentifier").value("demo@shelfsense.local"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.demo").value(true));
    }

    @Test
    void normalUserSessionDoesNotInheritDemoFlag() throws Exception {
        String email = "normal-" + UUID.randomUUID() + "@example.com";
        Account normal = new Account();
        normal.setLoginIdentifier(email);
        normal.setPasswordHash(passwordEncoder.encode("StrongPass123!"));
        normal.setRole(AccountRole.USER);
        normal.setEnabled(true);
        accountRepository.saveAndFlush(normal);

        String loginBody = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginIdentifier\":\"" + email + "\",\"password\":\"StrongPass123!\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String normalToken = JsonPath.read(loginBody, "$.accessToken");
        Jwt decoded = jwtDecoder.decode(normalToken);
        assertThat(decoded.getClaims()).doesNotContainKey("demo");

        mvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginIdentifier").value(email))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.demo").value(false));
    }

    @Test
    void disabledDemoAccountCannotReceiveOrUseDemoToken() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/demo"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.accessToken");

        demoAccount.setEnabled(false);
        accountRepository.saveAndFlush(demoAccount);

        mvc.perform(post("/api/v1/auth/demo"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void demoAccountWithAdminRoleIsRejected() throws Exception {
        demoAccount.setRole(AccountRole.ADMIN);
        accountRepository.saveAndFlush(demoAccount);

        mvc.perform(post("/api/v1/auth/demo"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    @Test
    void demoTokenExpirationMatchesConfiguredWindow() throws Exception {
        Instant before = Instant.now().minusSeconds(2);
        String body = mvc.perform(post("/api/v1/auth/demo"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String expiresAtStr = JsonPath.read(body, "$.expiresAt");
        Instant expiresAt = Instant.parse(expiresAtStr);
        assertThat(expiresAt).isAfter(before.plus(Duration.ofMinutes(44)));
        assertThat(expiresAt).isBefore(Instant.now().plus(Duration.ofMinutes(46)));
    }

    @Test
    void passwordLoginForDemoAccountIsExplicitlyRejectedWhileNormalUsersCanAuthenticate() throws Exception {
        demoAccount.setPasswordHash(passwordEncoder.encode("KnownDemoPassword123!"));
        accountRepository.saveAndFlush(demoAccount);

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginIdentifier\":\"demo@shelfsense.local\",\"password\":\"KnownDemoPassword123!\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginIdentifier\":\"  DEMO@ShelfSense.LOCAL \",\"password\":\"KnownDemoPassword123!\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));

        // Demo endpoint still works cleanly
        mvc.perform(post("/api/v1/auth/demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }
}
