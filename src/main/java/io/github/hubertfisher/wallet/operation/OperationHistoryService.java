package io.github.hubertfisher.wallet.operation;

import io.github.hubertfisher.wallet.account.AccountService;
import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OperationHistoryService {

    // The id breaks ties between equal timestamps, otherwise pages could overlap
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final AccountService accountService;
    private final OperationRepository operations;

    OperationHistoryService(AccountService accountService, OperationRepository operations) {
        this.accountService = accountService;
        this.operations = operations;
    }

    /**
     * Returns a page of the account's incoming and outgoing operations, newest first.
     *
     * @throws ApiException with {@link ErrorCode#ACCOUNT_NOT_FOUND} if the client has no such account
     */
    @Transactional(readOnly = true)
    public Page<Operation> findPage(UUID clientId, UUID accountId, int page, int size) {
        var account = accountService.get(accountId, clientId);
        return operations.findByAccountId(account.getId(), PageRequest.of(page, size, NEWEST_FIRST));
    }
}
