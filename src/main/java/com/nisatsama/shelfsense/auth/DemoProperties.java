package com.nisatsama.shelfsense.auth;

import com.nisatsama.shelfsense.account.Account;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Configuration properties controlling passwordless recruiter demo access.
 */
@Component
public class DemoProperties {

    private final boolean enabled;
    private final String accountIdentifier;
    private final Duration tokenExpiration;

    public DemoProperties(
            @Value("${shelfsense.demo.enabled:false}") boolean enabled,
            @Value("${shelfsense.demo.account-identifier:demo@shelfsense.local}") String accountIdentifier,
            @Value("${shelfsense.demo.token-expiration:PT45M}") Duration tokenExpiration
    ) {
        if (tokenExpiration == null || tokenExpiration.isZero() || tokenExpiration.isNegative()) {
            throw new IllegalArgumentException("Demo token expiration must be a positive duration.");
        }
        this.enabled = enabled;
        this.accountIdentifier = Account.normalize(accountIdentifier);
        this.tokenExpiration = tokenExpiration;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getAccountIdentifier() {
        return accountIdentifier;
    }

    public Duration getTokenExpiration() {
        return tokenExpiration;
    }
}
