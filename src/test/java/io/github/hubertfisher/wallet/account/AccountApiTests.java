package io.github.hubertfisher.wallet.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.hubertfisher.wallet.PostgresTestConfiguration;
import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Каждый тест берёт нового клиента, поэтому данные тестов не пересекаются. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class AccountApiTests {

    private static final String ACCOUNTS = "/api/v1/accounts";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountService accountService;

    private final UUID clientId = UUID.randomUUID();

    @Test
    void opensActiveAccountWithZeroBalance() throws Exception {
        mockMvc.perform(post(ACCOUNTS).header("X-Client-Id", clientId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.balance").value("0.00"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    void returnsSameAccountAfterOpening() throws Exception {
        var created = mockMvc.perform(post(ACCOUNTS).header("X-Client-Id", clientId))
                .andReturn().getResponse().getContentAsString();
        var accountId = accountService.findAll(clientId).getFirst().getId();

        mockMvc.perform(get(ACCOUNTS + "/" + accountId).header("X-Client-Id", clientId))
                .andExpect(status().isOk())
                .andExpect(content().json(created));
    }

    @Test
    void listsOnlyOwnAccounts() throws Exception {
        var first = accountService.open(clientId);
        var second = accountService.open(clientId);
        accountService.open(UUID.randomUUID());

        mockMvc.perform(get(ACCOUNTS).header("X-Client-Id", clientId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(first.getId().toString()))
                .andExpect(jsonPath("$[1].id").value(second.getId().toString()));
    }

    @Test
    void hidesForeignAccountAsMissing() throws Exception {
        var foreign = accountService.open(UUID.randomUUID());

        for (var id : List.of(foreign.getId(), UUID.randomUUID())) {
            mockMvc.perform(get(ACCOUNTS + "/" + id).header("X-Client-Id", clientId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        }
    }

    @Test
    void rejectsInvalidAccountId() throws Exception {
        mockMvc.perform(get(ACCOUNTS + "/not-a-uuid").header("X-Client-Id", clientId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void rejectsFourthAccount() throws Exception {
        for (int i = 0; i < 3; i++) {
            accountService.open(clientId);
        }

        mockMvc.perform(post(ACCOUNTS).header("X-Client-Id", clientId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LIMIT_REACHED"));
    }

    @Test
    void keepsLimitWhenRequestsAreConcurrent() throws Exception {
        accountService.open(clientId);
        accountService.open(clientId);

        int requests = 8;
        var ready = new CountDownLatch(requests);
        var start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(requests)) {
            for (int i = 0; i < requests; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return tryOpen();
                }));
            }
            ready.await();
            start.countDown();
        }

        int opened = 0;
        for (var result : results) {
            if (result.get()) {
                opened++;
            }
        }
        assertThat(opened).isEqualTo(1);
        assertThat(accountService.findAll(clientId)).hasSize(3);
    }

    private boolean tryOpen() {
        try {
            accountService.open(clientId);
            return true;
        } catch (ApiException ex) {
            assertThat(ex.code()).isEqualTo(ErrorCode.ACCOUNT_LIMIT_REACHED);
            return false;
        }
    }
}
