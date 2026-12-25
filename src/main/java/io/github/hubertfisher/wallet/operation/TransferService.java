package io.github.hubertfisher.wallet.operation;

import io.github.hubertfisher.wallet.account.Account;
import io.github.hubertfisher.wallet.account.AccountRepository;
import io.github.hubertfisher.wallet.account.AccountStatus;
import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {

    private final AccountRepository accounts;
    private final OperationRepository operations;

    TransferService(AccountRepository accounts, OperationRepository operations) {
        this.accounts = accounts;
        this.operations = operations;
    }

    /**
     * Transfers money from the client's account to any other account. Repeating a completed request
     * with the same idempotency key returns the original operation and does not change the balances.
     *
     * @throws ApiException with {@link ErrorCode#SAME_ACCOUNT}, {@link ErrorCode#IDEMPOTENCY_KEY_REUSED},
     *     {@link ErrorCode#ACCOUNT_NOT_FOUND}, {@link ErrorCode#RECIPIENT_NOT_FOUND},
     *     {@link ErrorCode#ACCOUNT_BLOCKED} or {@link ErrorCode#INSUFFICIENT_FUNDS}
     */
    @Transactional
    public Operation transfer(
            UUID clientId, UUID fromAccountId, UUID toAccountId, String idempotencyKey, BigDecimal amount) {
        if (fromAccountId.equals(toAccountId)) {
            throw new ApiException(ErrorCode.SAME_ACCOUNT);
        }

        operations.lockIdempotencyKey(clientId + ":" + idempotencyKey);

        // The key is checked before the account state so that a retry succeeds even if the money has been spent since
        var existing = operations.findByClientIdAndIdempotencyKey(clientId, idempotencyKey);
        if (existing.isPresent()) {
            var operation = existing.get();
            if (!isSameTransfer(operation, fromAccountId, toAccountId, amount)) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            return operation;
        }

        var lockedAccounts = accounts.findAllForUpdate(List.of(fromAccountId, toAccountId)).stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
        var sender = lockedAccounts.get(fromAccountId);
        if (sender == null || !sender.getClientId().equals(clientId)) {
            throw new ApiException(ErrorCode.ACCOUNT_NOT_FOUND);
        }
        var recipient = lockedAccounts.get(toAccountId);
        if (recipient == null) {
            throw new ApiException(ErrorCode.RECIPIENT_NOT_FOUND);
        }
        if (sender.getStatus() == AccountStatus.BLOCKED || recipient.getStatus() == AccountStatus.BLOCKED) {
            throw new ApiException(ErrorCode.ACCOUNT_BLOCKED);
        }

        sender.withdraw(amount);
        recipient.deposit(amount);
        return operations.save(Operation.transfer(clientId, idempotencyKey, fromAccountId, toAccountId, amount));
    }

    private static boolean isSameTransfer(
            Operation operation, UUID fromAccountId, UUID toAccountId, BigDecimal amount) {
        return operation.getType() == OperationType.TRANSFER
                && operation.getFromAccountId().equals(fromAccountId)
                && operation.getToAccountId().equals(toAccountId)
                && operation.getAmount().compareTo(amount) == 0;
    }
}
