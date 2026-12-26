package com.urbanpulse.audit.exception;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.tracing.RequestId;
import com.urbanpulse.audit.tracing.RequestIdFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Unit test of the error contract: standalone MockMvc with a test-only controller and the
// request-id filter, no Spring context, no database and no broker.
class GlobalExceptionHandlerTest {

    private static final String UUID_REGEX =
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new RequestIdFilter())
                .build();
    }

    @Test
    void typeMismatchReturns400WithApiError() throws Exception {
        mockMvc.perform(get("/test/items/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.title").value("Invalid request"))
                .andExpect(jsonPath("$.type").value("https://api.urbanpulse.com/problems/bad_request"))
                .andExpect(jsonPath("$.instance").value("/test/items/not-a-uuid"))
                .andExpect(header().exists(RequestId.HEADER));
    }

    @Test
    void unreadableBodyReturns400() throws Exception {
        mockMvc.perform(post("/test/items").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void illegalArgumentReturns400WithItsMessage() throws Exception {
        mockMvc.perform(get("/test/illegal-argument"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.detail").value("size is out of range"));
    }

    @Test
    void missingParameterReturns400() throws Exception {
        mockMvc.perform(get("/test/search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MISSING_INPUT"));
    }

    @Test
    void validationErrorReturns422WithFieldErrors() throws Exception {
        mockMvc.perform(post("/test/items").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_FIELD"));
    }

    @Test
    void resourceNotFoundReturns404WithApiError() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(get("/test/items/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.title").value("Resource not found"))
                .andExpect(jsonPath("$.detail").value("Audit event " + id + " not found"))
                .andExpect(jsonPath("$.instance").value("/test/items/" + id))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(header().exists(RequestId.HEADER));
    }

    @Test
    void wrongMethodReturns405InsteadOf500() throws Exception {
        mockMvc.perform(delete("/test/items/" + UUID.randomUUID()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void unexpectedErrorReturns500WithoutInternalDetails() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("s3cr3t").doesNotContain("IllegalStateException");
    }

    @Test
    void reusesValidIncomingRequestId() throws Exception {
        String incoming = "req-12345.abc_DEF";

        mockMvc.perform(get("/test/boom").header(RequestId.HEADER, incoming))
                .andExpect(header().string(RequestId.HEADER, incoming))
                .andExpect(jsonPath("$.requestId").value(incoming));
    }

    @Test
    void generatesUuidRequestIdWhenHeaderIsMissing() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/boom")).andReturn();

        assertGeneratedRequestId(result);
    }

    @Test
    void replacesInvalidIncomingRequestId() throws Exception {
        String invalid = "bad id <script>";

        MvcResult result = mockMvc.perform(get("/test/boom")
                        .header(RequestId.HEADER, invalid))
                .andReturn();

        String headerValue = assertGeneratedRequestId(result);
        assertThat(headerValue).isNotEqualTo(invalid);
    }

    @Test
    void notFoundRepeatsRequestIdInHeaderAndBody() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/items/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andReturn();

        assertGeneratedRequestId(result);
    }

    @Test
    void setsHeaderItselfWhenTheFilterDidNotRun() throws Exception {
        MockMvc withoutFilter = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        assertGeneratedRequestId(withoutFilter.perform(get("/test/boom")).andReturn());
    }

    private String assertGeneratedRequestId(MvcResult result) throws Exception {
        // Exactly one header: the handler must not add a second copy to the filter's.
        assertThat(result.getResponse().getHeaders(RequestId.HEADER)).hasSize(1);
        String headerValue = result.getResponse().getHeader(RequestId.HEADER);
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());

        assertThat(headerValue).matches(UUID_REGEX);
        assertThat(body.get("requestId").asText()).isEqualTo(headerValue);
        return headerValue;
    }

    @RestController
    @RequestMapping("/test")
    static class TestController {

        @GetMapping("/items/{id}")
        String findItem(@PathVariable UUID id) {
            throw new ResourceNotFoundException("Audit event " + id + " not found");
        }

        @PostMapping("/items")
        String createItem(@Valid @RequestBody TestRequest request) {
            return "created";
        }

        @GetMapping("/search")
        String search(@RequestParam int page) {
            return "page " + page;
        }

        @GetMapping("/illegal-argument")
        String illegalArgument() {
            throw new IllegalArgumentException("size is out of range");
        }

        @GetMapping("/boom")
        String boom() {
            throw new IllegalStateException("database password s3cr3t leaked");
        }
    }

    static class TestRequest {

        @NotBlank
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }
}
