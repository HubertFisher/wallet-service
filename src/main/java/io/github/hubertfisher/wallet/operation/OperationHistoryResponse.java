package io.github.hubertfisher.wallet.operation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;

record OperationHistoryResponse(List<Item> items, int page, int size, long totalItems) {

    static OperationHistoryResponse from(Page<Operation> operations, UUID accountId) {
        return new OperationHistoryResponse(
                operations.stream().map(operation -> Item.from(operation, accountId)).toList(),
                operations.getNumber(),
                operations.getSize(),
                operations.getTotalElements());
    }

    record Item(
            UUID id,
            OperationType type,
            OperationDirection direction,
            UUID counterpartyAccountId,
            String amount,
            Instant createdAt) {

        private static Item from(Operation operation, UUID accountId) {
            boolean outgoing = accountId.equals(operation.getFromAccountId());
            return new Item(
                    operation.getId(),
                    operation.getType(),
                    outgoing ? OperationDirection.OUT : OperationDirection.IN,
                    outgoing ? operation.getToAccountId() : operation.getFromAccountId(),
                    operation.getAmount().setScale(2).toPlainString(),
                    operation.getCreatedAt());
        }
    }
}
