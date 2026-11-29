package com.nisatsama.shelfsense.auth;

import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Validates demo mode availability and issues restricted demo JWTs without accepting client credentials.
 */
@Service
public class DemoAuthService {

    private final DemoProperties demoProperties;
    private final AccountRepository accountRepository;
    private final JwtTokenService tokenService;

    public DemoAuthService(
            DemoProperties demoProperties,
            AccountRepository accountRepository,
            JwtTokenService tokenService
    ) {
        this.demoProperties = demoProperties;
        this.accountRepository = accountRepository;
        this.tokenService = tokenService;
    }

    @Transactional(readOnly = true)
    public JwtTokenService.IssuedToken issueDemoToken() {
        if (!demoProperties.isEnabled()) {
            throw new AccessDeniedException("Live demo mode is currently disabled.");
        }

        String identifier = demoProperties.getAccountIdentifier();
        if (identifier == null || identifier.isBlank()) {
            throw new AccessDeniedException("Live demo account is not configured.");
        }

        Account demoAccount = accountRepository.findByLoginIdentifier(identifier)
                .orElseThrow(() -> new AccessDeniedException("Live demo account is not available."));

        if (!demoAccount.isEnabled()) {
            throw new AccessDeniedException("Live demo account is currently disabled.");
        }

        if (demoAccount.getRole() != AccountRole.USER) {
            throw new AccessDeniedException("Live demo account cannot hold elevated privileges.");
        }

        return tokenService.issueDemo(demoAccount);
    }
}
