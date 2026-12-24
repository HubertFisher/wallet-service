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

    @Transactional
    public Account open(UUID clientId) {
        // Сначала блокировка, потом подсчёт: иначе два запроса увидят по 2 счёта и создадут третий и четвёртый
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

    /** Чужой счёт неотличим от несуществующего (ERR-6). */
    @Transactional(readOnly = true)
    public Account get(UUID accountId, UUID clientId) {
        return accounts.findByIdAndClientId(accountId, clientId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
    }
}
