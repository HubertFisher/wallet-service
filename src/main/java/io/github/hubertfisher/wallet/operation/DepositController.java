package io.github.hubertfisher.wallet.operation;

import io.github.hubertfisher.wallet.common.client.CurrentClient;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts/{accountId}/deposits")
class DepositController {

    private final DepositService depositService;

    DepositController(DepositService depositService) {
        this.depositService = depositService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    DepositResponse deposit(
            @PathVariable UUID accountId,
            @CurrentClient UUID clientId,
            @RequestHeader("Idempotency-Key") @Size(min = 1, max = 100) String idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        return DepositResponse.from(depositService.deposit(clientId, accountId, idempotencyKey, request.amount()));
    }
}
