package io.github.hubertfisher.wallet.operation;

import io.github.hubertfisher.wallet.account.AccountRepository;
import io.github.hubertfisher.wallet.account.AccountStatus;
import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DepositService {

    private final AccountRepository accounts;
    private final OperationRepository operations;

    DepositService(AccountRepository accounts, OperationRepository operations) {
        this.accounts = accounts;
        this.operations = operations;
    }

    /**
     * Deposits money to the client's account. Repeating a completed request with the same
     * idempotency key returns the original operation and does not change the balance.
     *
     * @throws ApiException with {@link ErrorCode#IDEMPOTENCY_KEY_REUSED} if the key was used with
     *     different data, {@link ErrorCode#ACCOUNT_NOT_FOUND} if the client has no such account, or
     *     {@link ErrorCode#ACCOUNT_BLOCKED} if the account is blocked
     */
    @Transactional
    public Operation deposit(UUID clientId, UUID accountId, String idempotencyKey, BigDecimal amount) {
        operations.lockIdempotencyKey(clientId + ":" + idempotencyKey);

        // The key is checked before the account state so that a retry succeeds even if the account was blocked since
        var existing = operations.findByClientIdAndIdempotencyKey(clientId, idempotencyKey);
        if (existing.isPresent()) {
            var operation = existing.get();
            if (!isSameDeposit(operation, accountId, amount)) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            return operation;
        }

        var account = accounts.findForUpdate(accountId, clientId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
        if (account.getStatus() == AccountStatus.BLOCKED) {
            throw new ApiException(ErrorCode.ACCOUNT_BLOCKED);
        }

        account.deposit(amount);
        return operations.save(Operation.deposit(clientId, idempotencyKey, accountId, amount));
    }

    private static boolean isSameDeposit(Operation operation, UUID accountId, BigDecimal amount) {
        return operation.getType() == OperationType.DEPOSIT
                && operation.getToAccountId().equals(accountId)
                && operation.getAmount().compareTo(amount) == 0;
    }
}
