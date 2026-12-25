package io.github.hubertfisher.wallet.operation;

import java.time.Instant;
import java.util.UUID;

record DepositResponse(UUID id, OperationType type, UUID toAccountId, String amount, Instant createdAt) {

    static DepositResponse from(Operation operation) {
        return new DepositResponse(
                operation.getId(),
                operation.getType(),
                operation.getToAccountId(),
                operation.getAmount().setScale(2).toPlainString(),
                operation.getCreatedAt());
    }
}
