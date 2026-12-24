package io.github.hubertfisher.wallet.account;

import io.github.hubertfisher.wallet.common.client.CurrentClient;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
class AccountController {

    private final AccountService accountService;

    AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AccountResponse open(@CurrentClient UUID clientId) {
        return AccountResponse.from(accountService.open(clientId));
    }

    @GetMapping
    List<AccountResponse> findAll(@CurrentClient UUID clientId) {
        return accountService.findAll(clientId).stream()
                .map(AccountResponse::from)
                .toList();
    }

    @GetMapping("/{accountId}")
    AccountResponse get(@PathVariable UUID accountId, @CurrentClient UUID clientId) {
        return AccountResponse.from(accountService.get(accountId, clientId));
    }
}
