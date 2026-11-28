package com.nisatsama.shelfsense;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RecruiterDemoDisabledIntegrationTests {

    @Autowired MockMvc mvc;
    @Autowired AccountRepository accountRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void ensureDemoAccountExists() {
        accountRepository.findByLoginIdentifier("demo@shelfsense.local").orElseGet(() -> {
            Account account = new Account();
            account.setLoginIdentifier("demo@shelfsense.local");
            account.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString() + UUID.randomUUID()));
            account.setRole(AccountRole.USER);
            account.setEnabled(true);
            return accountRepository.saveAndFlush(account);
        });
    }

    @Test
    void demoEndpointIsRejectedWhenDisabledByDefault() throws Exception {
        mvc.perform(post("/api/v1/auth/demo"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    @Test
    void passwordLoginForDemoAccountIsAlsoRejectedWhenDemoIsDisabled() throws Exception {
        Account demo = accountRepository.findByLoginIdentifier("demo@shelfsense.local").orElseThrow();
        demo.setPasswordHash(passwordEncoder.encode("KnownDemoPassword123!"));
        accountRepository.saveAndFlush(demo);

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginIdentifier\":\"demo@shelfsense.local\",\"password\":\"KnownDemoPassword123!\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }
}
