package io.github.hubertfisher.wallet.common;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.hubertfisher.wallet.common.client.CurrentClient;
import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = ApiFoundationTests.StubController.class)
@Import(ApiFoundationTests.StubController.class)
class ApiFoundationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void passesClientIdToController() throws Exception {
        var clientId = UUID.randomUUID();

        mockMvc.perform(get("/test/client").header("X-Client-Id", clientId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(clientId.toString()));
    }

    @Test
    void rejectsRequestWithoutClientId() throws Exception {
        mockMvc.perform(get("/test/client"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-uuid"})
    void rejectsInvalidClientId(String clientId) throws Exception {
        mockMvc.perform(get("/test/client").header("X-Client-Id", clientId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void returnsProblemDetailsFromContract() throws Exception {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("Недостаточно средств на счёте"))
                .andExpect(jsonPath("$.instance").value("/test/conflict"))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{broken"})
    void rejectsInvalidBody(String body) throws Exception {
        mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void addsCodeToUnknownPath() throws Exception {
        mockMvc.perform(get("/unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.instance").value("/unknown"));
    }

    @Test
    void hidesInternalErrorDetails() throws Exception {
        mockMvc.perform(get("/test/failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("secret"))));
    }

    @RestController
    static class StubController {

        @GetMapping("/test/client")
        UUID client(@CurrentClient UUID clientId) {
            return clientId;
        }

        @GetMapping("/test/conflict")
        void conflict() {
            throw new ApiException(ErrorCode.INSUFFICIENT_FUNDS);
        }

        @PostMapping("/test/body")
        void body(@Valid @RequestBody Body body) {
        }

        @GetMapping("/test/failure")
        void failure() {
            throw new IllegalStateException("secret");
        }
    }

    record Body(@NotNull String value) {
    }
}
