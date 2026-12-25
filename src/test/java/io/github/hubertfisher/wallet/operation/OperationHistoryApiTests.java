package io.github.hubertfisher.wallet.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.hubertfisher.wallet.PostgresTestConfiguration;
import io.github.hubertfisher.wallet.account.AccountService;
import io.github.hubertfisher.wallet.common.error.ApiException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class OperationHistoryApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountService accountService;

    @Autowired
    private DepositService depositService;

    @Autowired
    private TransferService transferService;

    @Autowired
    private OperationHistoryService operationHistoryService;

    @Autowired
    private JdbcClient jdbcClient;

    // Unique clients per test isolate data in the shared database
    private final UUID clientId = UUID.randomUUID();
    private final UUID otherClientId = UUID.randomUUID();

    private UUID accountId;
    private UUID otherAccountId;

    @BeforeEach
    void openAccounts() {
        accountId = accountService.open(clientId).getId();
        otherAccountId = accountService.open(otherClientId).getId();
    }

    @Test
    void returnsIncomingAndOutgoingOperationsNewestFirst() throws Exception {
        var deposit = deposit("key-1", "10000.00");
        var outgoing = transferService.transfer(
                clientId, accountId, otherAccountId, "key-2", new BigDecimal("5000.00"));
        var incoming = transferService.transfer(
                otherClientId, otherAccountId, accountId, "key-1", new BigDecimal("1500.50"));

        history("")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "items": [
                            {
                              "id": "%s",
                              "type": "TRANSFER",
                              "direction": "IN",
                              "counterpartyAccountId": "%s",
                              "amount": "1500.50",
                              "createdAt": "%s"
                            },
                            {
                              "id": "%s",
                              "type": "TRANSFER",
                              "direction": "OUT",
                              "counterpartyAccountId": "%s",
                              "amount": "5000.00",
                              "createdAt": "%s"
                            },
                            {
                              "id": "%s",
                              "type": "DEPOSIT",
                              "direction": "IN",
                              "counterpartyAccountId": null,
                              "amount": "10000.00",
                              "createdAt": "%s"
                            }
                          ],
                          "page": 0,
                          "size": 20,
                          "totalItems": 3
                        }
                        """.formatted(
                                incoming.getId(), otherAccountId, incoming.getCreatedAt(),
                                outgoing.getId(), otherAccountId, outgoing.getCreatedAt(),
                                deposit.getId(), deposit.getCreatedAt()),
                        JsonCompareMode.STRICT));
    }

    @Test
    void returnsEmptyHistoryForNewAccount() throws Exception {
        history("")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items": [], "page": 0, "size": 20, "totalItems": 0}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void splitsHistoryIntoPages() throws Exception {
        List<String> newestFirst = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            newestFirst.addFirst(deposit("key-" + i, "100.00").getId().toString());
        }

        history("?page=0&size=2")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(newestFirst.get(0)))
                .andExpect(jsonPath("$.items[1].id").value(newestFirst.get(1)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(5));
        history("?page=2&size=2")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(newestFirst.get(4)))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.totalItems").value(5));
        history("?page=3&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalItems").value(5));
    }

    @Test
    void keepsPagesConsistentWhenTimestampsAreEqual() {
        List<UUID> operationIds = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            operationIds.add(deposit("key-" + i, "100.00").getId());
        }
        jdbcClient.sql("UPDATE operations SET created_at = now() WHERE to_account_id = ?").param(accountId).update();

        List<UUID> pagedIds = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            operationHistoryService.findPage(clientId, accountId, page, 2).forEach(o -> pagedIds.add(o.getId()));
        }

        // PostgreSQL orders UUIDs like their text form, unlike UUID.compareTo
        operationIds.sort(Comparator.comparing(UUID::toString).reversed());
        assertThat(pagedIds).isEqualTo(operationIds);
    }

    @Test
    void excludesOperationsOfOtherAccounts() throws Exception {
        var secondAccountId = accountService.open(clientId).getId();
        depositService.deposit(clientId, secondAccountId, "key-1", new BigDecimal("100.00"));
        depositService.deposit(otherClientId, otherAccountId, "key-1", new BigDecimal("100.00"));

        history("").andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void excludesRejectedOperations() throws Exception {
        assertThatThrownBy(() -> transferService.transfer(
                        clientId, accountId, otherAccountId, "key-1", new BigDecimal("100.00")))
                .isInstanceOf(ApiException.class);

        history("").andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void remainsAvailableForBlockedAccount() throws Exception {
        deposit("key-1", "100.00");
        jdbcClient.sql("UPDATE accounts SET status = 'BLOCKED' WHERE id = ?").param(accountId).update();

        history("").andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void hidesForeignAccountAsMissing() throws Exception {
        for (var id : List.of(otherAccountId, UUID.randomUUID())) {
            mockMvc.perform(get("/api/v1/accounts/{accountId}/operations", id).header("X-Client-Id", clientId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"?page=-1", "?page=1000001", "?page=abc", "?size=0", "?size=101"})
    void rejectsInvalidPaging(String query) throws Exception {
        history(query)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?size=1", "?size=100", "?page=1000000&size=100"})
    void acceptsBoundaryPaging(String query) throws Exception {
        history(query).andExpect(status().isOk());
    }

    private Operation deposit(String idempotencyKey, String amount) {
        return depositService.deposit(clientId, accountId, idempotencyKey, new BigDecimal(amount));
    }

    private ResultActions history(String query) throws Exception {
        return mockMvc.perform(get("/api/v1/accounts/" + accountId + "/operations" + query)
                .header("X-Client-Id", clientId));
    }
}
