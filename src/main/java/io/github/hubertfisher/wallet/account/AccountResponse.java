package io.github.hubertfisher.wallet.account;

import java.time.Instant;
import java.util.UUID;

record AccountResponse(UUID id, String balance, AccountStatus status, Instant createdAt) {

    static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getBalance().toPlainString(),
                account.getStatus(),
                account.getCreatedAt());
    }
}
