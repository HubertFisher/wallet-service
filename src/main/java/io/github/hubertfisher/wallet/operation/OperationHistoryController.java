package io.github.hubertfisher.wallet.operation;

import io.github.hubertfisher.wallet.common.client.CurrentClient;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts/{accountId}/operations")
class OperationHistoryController {

    // Keeps the row offset within the int range supported by Spring Data JPA
    private static final int MAX_PAGE = 1_000_000;

    private final OperationHistoryService operationHistoryService;

    OperationHistoryController(OperationHistoryService operationHistoryService) {
        this.operationHistoryService = operationHistoryService;
    }

    @GetMapping
    OperationHistoryResponse findPage(
            @PathVariable UUID accountId,
            @CurrentClient UUID clientId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return OperationHistoryResponse.from(
                operationHistoryService.findPage(clientId, accountId, page, size), accountId);
    }
}
