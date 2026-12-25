package io.github.hubertfisher.wallet.operation;

import java.time.Instant;
import java.util.UUID;

record TransferResponse(
        UUID id, OperationType type, UUID fromAccountId, UUID toAccountId, String amount, Instant createdAt) {

    static TransferResponse from(Operation operation) {
        return new TransferResponse(
                operation.getId(),
                operation.getType(),
                operation.getFromAccountId(),
                operation.getToAccountId(),
                operation.getAmount().setScale(2).toPlainString(),
                operation.getCreatedAt());
    }
}
