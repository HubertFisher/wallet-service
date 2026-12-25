package io.github.hubertfisher.wallet.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.hubertfisher.wallet.PostgresTestConfiguration;
import io.github.hubertfisher.wallet.account.AccountService;
import io.github.hubertfisher.wallet.account.AccountStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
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
class DepositApiTests {

    private static final int CONCURRENT_REQUESTS = 8;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountService accountService;

    @Autowired
    private DepositService depositService;

    @Autowired
    private JdbcClient jdbcClient;

    // A unique client per test isolates data in the shared database
    private final UUID clientId = UUID.randomUUID();

    private UUID accountId;

    @BeforeEach
    void openAccount() {
        accountId = accountService.open(clientId).getId();
    }

    @Test
    void increasesBalance() throws Exception {
        deposit("key-1", "5000.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.type").value("DEPOSIT"))
                .andExpect(jsonPath("$.toAccountId").value(accountId.toString()))
                .andExpect(jsonPath("$.amount").value("5000.00"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
        deposit("key-2", "250.5")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value("250.50"));

        assertBalance("5250.50");
    }

    @Test
    void returnsOriginalResultOnRetry() throws Exception {
        var original = deposit("key-1", "100").andReturn().getResponse().getContentAsString();

        deposit("key-1", "100.00")
                .andExpect(status().isCreated())
                .andExpect(content().string(original));

        assertBalance("100.00");
    }

    @Test
    void returnsOriginalResultOnRetryAfterAccountWasBlocked() throws Exception {
        var original = deposit("key-1", "100.00").andReturn().getResponse().getContentAsString();
        setAccountStatus(AccountStatus.BLOCKED);

        deposit("key-1", "100.00")
                .andExpect(status().isCreated())
                .andExpect(content().string(original));
    }

    @Test
    void rejectsReusedKeyWithDifferentAmount() throws Exception {
        deposit("key-1", "100.00");

        deposit("key-1", "200.00")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        assertBalance("100.00");
    }

    @Test
    void rejectsReusedKeyWithDifferentAccount() throws Exception {
        var otherAccountId = accountService.open(clientId).getId();
        deposit("key-1", "100.00");

        mockMvc.perform(depositRequest(clientId, otherAccountId, "100.00").header("Idempotency-Key", "key-1"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void allowsSameKeyForDifferentClients() throws Exception {
        var otherClientId = UUID.randomUUID();
        var otherAccountId = accountService.open(otherClientId).getId();
        deposit("key-1", "100.00");

        mockMvc.perform(depositRequest(otherClientId, otherAccountId, "200.00").header("Idempotency-Key", "key-1"))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.00", "1000000.00"})
    void acceptsBoundaryAmounts(String amount) throws Exception {
        deposit("key-1", amount).andExpect(status().isCreated());

        assertBalance(amount);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-5.00", "0.99", "1000000.01", "10.001", "abc", ""})
    void rejectsInvalidAmount(String amount) throws Exception {
        deposit("key-1", amount)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertBalance("0.00");
    }

    @Test
    void rejectsRequestWithoutKey() throws Exception {
        mockMvc.perform(depositRequest(clientId, accountId, "100.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void validatesKeyLength() throws Exception {
        deposit("k".repeat(100), "100.00").andExpect(status().isCreated());

        for (var key : List.of("", "k".repeat(101))) {
            deposit(key, "100.00")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @Test
    void hidesForeignAccountAsMissing() throws Exception {
        mockMvc.perform(depositRequest(UUID.randomUUID(), accountId, "100.00").header("Idempotency-Key", "key-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));

        assertBalance("0.00");
    }

    @Test
    void rejectedDepositDoesNotConsumeKey() throws Exception {
        setAccountStatus(AccountStatus.BLOCKED);
        deposit("key-1", "100.00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_BLOCKED"));
        assertBalance("0.00");

        setAccountStatus(AccountStatus.ACTIVE);
        deposit("key-1", "100.00").andExpect(status().isCreated());
        assertBalance("100.00");
    }

    @Test
    void appliesConcurrentRetriesOnce() throws Exception {
        var operationIds = depositConcurrently(i -> "key-1");

        assertThat(operationIds).hasSize(1);
        assertBalance("5000.00");
    }

    @Test
    void appliesAllConcurrentDeposits() throws Exception {
        var operationIds = depositConcurrently(i -> "key-" + i);

        assertThat(operationIds).hasSize(CONCURRENT_REQUESTS);
        assertBalance("40000.00");
    }

    private ResultActions deposit(String idempotencyKey, String amount) throws Exception {
        return mockMvc.perform(depositRequest(clientId, accountId, amount).header("Idempotency-Key", idempotencyKey));
    }

    private static MockHttpServletRequestBuilder depositRequest(UUID clientId, UUID accountId, String amount) {
        return post("/api/v1/accounts/{accountId}/deposits", accountId)
                .header("X-Client-Id", clientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": "%s"}
                        """.formatted(amount));
    }

    private Set<UUID> depositConcurrently(IntFunction<String> idempotencyKeys) throws Exception {
        var ready = new CountDownLatch(CONCURRENT_REQUESTS);
        var start = new CountDownLatch(1);
        List<Future<Operation>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(CONCURRENT_REQUESTS)) {
            for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                var idempotencyKey = idempotencyKeys.apply(i);
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return depositService.deposit(clientId, accountId, idempotencyKey, new BigDecimal("5000.00"));
                }));
            }
            ready.await();
            start.countDown();
        }

        Set<UUID> operationIds = new HashSet<>();
        for (var result : results) {
            operationIds.add(result.get().getId());
        }
        return operationIds;
    }

    private void setAccountStatus(AccountStatus status) {
        jdbcClient.sql("UPDATE accounts SET status = ? WHERE id = ?")
                .params(status.name(), accountId)
                .update();
    }

    private void assertBalance(String expected) {
        assertThat(accountService.get(accountId, clientId).getBalance()).isEqualByComparingTo(expected);
    }
}
