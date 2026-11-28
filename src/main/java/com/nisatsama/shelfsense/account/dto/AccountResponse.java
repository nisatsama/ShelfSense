package com.nisatsama.shelfsense.account.dto;

import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRole;

import java.time.Instant;

public record AccountResponse(
        Long id,
        String loginIdentifier,
        AccountRole role,
        boolean enabled,
        boolean demo,
        Instant createdAt,
        Instant updatedAt
) {
    public static AccountResponse from(Account account) {
        return from(account, false);
    }

    public static AccountResponse from(Account account, boolean demo) {
        return new AccountResponse(
                account.getId(),
                account.getLoginIdentifier(),
                account.getRole(),
                account.isEnabled(),
                demo,
                account.getCreatedAt(),
                account.getUpdatedAt()
        );
    }
}
