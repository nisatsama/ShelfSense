package com.nisatsama.shelfsense.auth;

import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AccountUserDetailsService implements UserDetailsService {
    private final AccountRepository accounts;
    private final DemoProperties demoProperties;

    public AccountUserDetailsService(AccountRepository accounts, DemoProperties demoProperties) {
        this.accounts = accounts;
        this.demoProperties = demoProperties;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        String normalized = Account.normalize(username);
        String demoIdentifier = demoProperties.getAccountIdentifier();
        if (demoIdentifier != null && demoIdentifier.equals(normalized)) {
            throw new UsernameNotFoundException("Invalid credentials");
        }
        Account account = accounts.findByLoginIdentifier(normalized)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
        return User.withUsername(account.getLoginIdentifier())
                .password(account.getPasswordHash()).roles(account.getRole().name())
                .disabled(!account.isEnabled()).build();
    }
}
