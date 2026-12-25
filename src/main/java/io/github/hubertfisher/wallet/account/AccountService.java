package io.github.hubertfisher.wallet.account;

import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private static final int MAX_ACCOUNTS_PER_CLIENT = 3;

    private final AccountRepository accounts;

    AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /**
     * Opens a new account for the client.
     *
     * @throws ApiException with {@link ErrorCode#ACCOUNT_LIMIT_REACHED} if the client already has
     *     the maximum number of accounts
     */
    @Transactional
    public Account open(UUID clientId) {
        // The lock must precede the count, otherwise concurrent requests could exceed the limit
        accounts.lockAccountOpening(clientId.toString());
        if (accounts.countByClientId(clientId) >= MAX_ACCOUNTS_PER_CLIENT) {
            throw new ApiException(ErrorCode.ACCOUNT_LIMIT_REACHED);
        }
        return accounts.save(Account.open(clientId));
    }

    @Transactional(readOnly = true)
    public List<Account> findAll(UUID clientId) {
        return accounts.findAllByClientIdOrderByCreatedAtAscIdAsc(clientId);
    }

    /**
     * Returns the client's account.
     *
     * @throws ApiException with {@link ErrorCode#ACCOUNT_NOT_FOUND} if the account does not exist
     *     or belongs to another client; the two cases are deliberately indistinguishable
     */
    @Transactional(readOnly = true)
    public Account get(UUID accountId, UUID clientId) {
        return accounts.findByIdAndClientId(accountId, clientId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
    }
}
