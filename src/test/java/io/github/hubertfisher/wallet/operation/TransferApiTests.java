package io.github.hubertfisher.wallet.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.hubertfisher.wallet.ConcurrentTasks;
import io.github.hubertfisher.wallet.PostgresTestConfiguration;
import io.github.hubertfisher.wallet.account.AccountService;
import io.github.hubertfisher.wallet.account.AccountStatus;
import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class TransferApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountService accountService;

    @Autowired
    private DepositService depositService;

    @Autowired
    private TransferService transferService;

    @Autowired
    private JdbcClient jdbcClient;

    // Unique clients per test isolate data in the shared database
    private final UUID senderId = UUID.randomUUID();
    private final UUID recipientId = UUID.randomUUID();

    private UUID fromAccountId;
    private UUID toAccountId;

    @BeforeEach
    void openAccounts() {
        fromAccountId = accountService.open(senderId).getId();
        toAccountId = accountService.open(recipientId).getId();
        setBalance(fromAccountId, "10000.00");
    }

    @Test
    void movesMoneyBetweenAccounts() throws Exception {
        transfer("key-1", "2500.5")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.fromAccountId").value(fromAccountId.toString()))
                .andExpect(jsonPath("$.toAccountId").value(toAccountId.toString()))
                .andExpect(jsonPath("$.amount").value("2500.50"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        assertBalances("7499.50", "2500.50");
    }

    @Test
    void movesMoneyBetweenOwnAccounts() throws Exception {
        var ownAccountId = accountService.open(senderId).getId();

        mockMvc.perform(transferRequest(senderId, fromAccountId, ownAccountId, "4000.00")
                        .header("Idempotency-Key", "key-1"))
                .andExpect(status().isCreated());

        assertBalance(fromAccountId, "6000.00");
        assertBalance(ownAccountId, "4000.00");
    }

    @Test
    void allowsTransferOfEntireBalance() throws Exception {
        transfer("key-1", "10000.00").andExpect(status().isCreated());

        assertBalances("0.00", "10000.00");
    }

    @Test
    void rejectsTransferExceedingBalance() throws Exception {
        transfer("key-1", "10000.01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));

        assertBalances("10000.00", "0.00");
    }

    @Test
    void rejectedTransferDoesNotConsumeKey() throws Exception {
        transfer("key-1", "15000.00").andExpect(status().isConflict());
        depositService.deposit(senderId, fromAccountId, "deposit-1", new BigDecimal("5000.00"));

        transfer("key-1", "15000.00").andExpect(status().isCreated());

        assertBalances("0.00", "15000.00");
    }

    @Test
    void returnsOriginalResultOnRetryAfterMoneyWasSpent() throws Exception {
        var original = transfer("key-1", "10000").andReturn().getResponse().getContentAsString();

        transfer("key-1", "10000.00")
                .andExpect(status().isCreated())
                .andExpect(content().string(original));

        assertBalances("0.00", "10000.00");
    }

    @Test
    void rejectsReusedKeyWithDifferentData() throws Exception {
        var otherFromAccountId = accountService.open(senderId).getId();
        var otherToAccountId = accountService.open(recipientId).getId();
        transfer("key-1", "100.00");

        var requests = List.of(
                transferRequest(senderId, fromAccountId, toAccountId, "200.00"),
                transferRequest(senderId, otherFromAccountId, toAccountId, "100.00"),
                transferRequest(senderId, fromAccountId, otherToAccountId, "100.00"));
        for (var request : requests) {
            mockMvc.perform(request.header("Idempotency-Key", "key-1"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        }

        assertBalances("9900.00", "100.00");
    }

    @Test
    void rejectsKeyUsedForDeposit() throws Exception {
        depositService.deposit(senderId, fromAccountId, "key-1", new BigDecimal("100.00"));

        transfer("key-1", "100.00")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        assertBalances("10100.00", "0.00");
    }

    @Test
    void rejectsTransferToSameAccount() throws Exception {
        mockMvc.perform(transferRequest(senderId, fromAccountId, fromAccountId, "100.00")
                        .header("Idempotency-Key", "key-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SAME_ACCOUNT"));
    }

    @Test
    void hidesForeignSenderAccountAsMissing() throws Exception {
        for (var accountId : List.of(fromAccountId, UUID.randomUUID())) {
            mockMvc.perform(transferRequest(recipientId, accountId, toAccountId, "100.00")
                            .header("Idempotency-Key", "key-1"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        }

        assertBalances("10000.00", "0.00");
    }

    @Test
    void rejectsUnknownRecipient() throws Exception {
        mockMvc.perform(transferRequest(senderId, fromAccountId, UUID.randomUUID(), "100.00")
                        .header("Idempotency-Key", "key-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECIPIENT_NOT_FOUND"));

        assertBalance(fromAccountId, "10000.00");
    }

    @Test
    void rejectsTransferWhenEitherAccountIsBlocked() throws Exception {
        for (var accountId : List.of(fromAccountId, toAccountId)) {
            setStatus(accountId, AccountStatus.BLOCKED);
            transfer("key-1", "100.00")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_BLOCKED"));
            setStatus(accountId, AccountStatus.ACTIVE);
        }

        assertBalances("10000.00", "0.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-5.00", "0.99", "1000000.01", "10.001", "abc", ""})
    void rejectsInvalidAmount(String amount) throws Exception {
        transfer("key-1", amount)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertBalances("10000.00", "0.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"toAccountId\": \"7b1f0c1e-5d0a-4f43-9a53-0c6f5b1f2a10\", \"amount\": \"100.00\"}",
        "{\"fromAccountId\": \"7b1f0c1e-5d0a-4f43-9a53-0c6f5b1f2a10\", \"amount\": \"100.00\"}"
    })
    void rejectsMissingAccountId(String body) throws Exception {
        mockMvc.perform(post("/api/v1/transfers")
                        .header("X-Client-Id", senderId)
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void rejectsRequestWithoutKey() throws Exception {
        mockMvc.perform(transferRequest(senderId, fromAccountId, toAccountId, "100.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void rollsBackCompletelyWhenDatabaseUpdateFails() throws Exception {
        // Crediting the largest value that fits the column overflows it
        setBalance(toAccountId, "99999999999999999.99");

        transfer("key-1", "100.00")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        assertBalances("10000.00", "99999999999999999.99");
        assertThat(countOperations()).isZero();
    }

    /** CON-1. */
    @Test
    void doesNotOverdrawAccountOnConcurrentTransfers() throws Exception {
        var completed = ConcurrentTasks.runAll(List.of(
                () -> tryTransfer("key-1", "8000.00"),
                () -> tryTransfer("key-2", "8000.00")));

        assertThat(completed).containsExactlyInAnyOrder(true, false);
        assertBalances("2000.00", "8000.00");
    }

    /** CON-2. */
    @Test
    void appliesConcurrentTransfersToSameRecipient() throws Exception {
        var otherSenderId = UUID.randomUUID();
        var otherFromAccountId = accountService.open(otherSenderId).getId();
        setBalance(otherFromAccountId, "10000.00");
        var amount = new BigDecimal("5000.00");

        ConcurrentTasks.runAll(List.of(
                () -> transferService.transfer(senderId, fromAccountId, toAccountId, "key-1", amount),
                () -> transferService.transfer(otherSenderId, otherFromAccountId, toAccountId, "key-1", amount)));

        assertBalances("5000.00", "10000.00");
        assertBalance(otherFromAccountId, "5000.00");
    }

    /** CON-3. */
    @Test
    void appliesConcurrentRetriesOnce() throws Exception {
        var amount = new BigDecimal("1000.00");

        var operationIds = ConcurrentTasks.runAll(Collections.nCopies(8, () -> transferService
                .transfer(senderId, fromAccountId, toAccountId, "key-1", amount)
                .getId()));

        assertThat(operationIds).hasSize(8).containsOnly(operationIds.getFirst());
        assertBalances("9000.00", "1000.00");
    }

    @Test
    void completesOppositeTransfersWithoutDeadlock() throws Exception {
        setBalance(toAccountId, "10000.00");
        var amount = new BigDecimal("10.00");
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            var keyPrefix = "key-" + i + "-";
            tasks.add(() -> {
                for (int j = 0; j < 10; j++) {
                    transferService.transfer(senderId, fromAccountId, toAccountId, keyPrefix + j, amount);
                }
                return null;
            });
            tasks.add(() -> {
                for (int j = 0; j < 10; j++) {
                    transferService.transfer(recipientId, toAccountId, fromAccountId, keyPrefix + j, amount);
                }
                return null;
            });
        }

        ConcurrentTasks.runAll(tasks);

        assertBalances("10000.00", "10000.00");
        assertThat(countOperations()).isEqualTo(80);
    }

    private ResultActions transfer(String idempotencyKey, String amount) throws Exception {
        return mockMvc.perform(transferRequest(senderId, fromAccountId, toAccountId, amount)
                .header("Idempotency-Key", idempotencyKey));
    }

    private static MockHttpServletRequestBuilder transferRequest(
            UUID clientId, UUID fromAccountId, UUID toAccountId, String amount) {
        return post("/api/v1/transfers")
                .header("X-Client-Id", clientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": "%s", "toAccountId": "%s", "amount": "%s"}
                        """.formatted(fromAccountId, toAccountId, amount));
    }

    private boolean tryTransfer(String idempotencyKey, String amount) {
        try {
            transferService.transfer(senderId, fromAccountId, toAccountId, idempotencyKey, new BigDecimal(amount));
            return true;
        } catch (ApiException ex) {
            assertThat(ex.code()).isEqualTo(ErrorCode.INSUFFICIENT_FUNDS);
            return false;
        }
    }

    private void setBalance(UUID accountId, String balance) {
        jdbcClient.sql("UPDATE accounts SET balance = ? WHERE id = ?")
                .params(new BigDecimal(balance), accountId)
                .update();
    }

    private void setStatus(UUID accountId, AccountStatus status) {
        jdbcClient.sql("UPDATE accounts SET status = ? WHERE id = ?")
                .params(status.name(), accountId)
                .update();
    }

    private long countOperations() {
        return jdbcClient.sql("SELECT count(*) FROM operations WHERE client_id IN (?, ?)")
                .params(senderId, recipientId)
                .query(Long.class)
                .single();
    }

    private void assertBalances(String expectedFrom, String expectedTo) {
        assertBalance(fromAccountId, expectedFrom);
        assertBalance(toAccountId, expectedTo);
    }

    private void assertBalance(UUID accountId, String expected) {
        var balance = jdbcClient.sql("SELECT balance FROM accounts WHERE id = ?")
                .param(accountId)
                .query(BigDecimal.class)
                .single();
        assertThat(balance).isEqualByComparingTo(expected);
    }
}
