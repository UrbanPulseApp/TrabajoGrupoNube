package com.urbanpulse.audit.tracing;

import com.urbanpulse.audit.exception.ResourceNotFoundException;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the X-Request-ID contract of ADR-21, adapted from the monolith's test: every response
 * carries the header, a valid incoming id is reused, an invalid one is replaced, and error bodies
 * repeat the same value.
 */
@AutoConfigureMockMvc
@Import(RequestIdFilterTest.TracingTestController.class)
class RequestIdFilterTest extends AbstractIntegrationTest {

    private static final String UUID_PATTERN =
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";

    // Public endpoint that always exists in the service.
    private static final String PUBLIC_URL = "/actuator/health";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldGenerateRequestIdOnSuccessfulResponses() throws Exception {
        MvcResult result = mockMvc.perform(get(PUBLIC_URL))
                .andExpect(status().isOk())
                .andReturn();

        List<String> values = result.getResponse().getHeaders(RequestId.HEADER);
        assertThat(values).hasSize(1);
        assertThat(values.get(0)).matches(UUID_PATTERN);
    }

    @Test
    void shouldReuseValidIncomingRequestId() throws Exception {
        mockMvc.perform(get(PUBLIC_URL).header(RequestId.HEADER, "k6-run_42.load-test"))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestId.HEADER, "k6-run_42.load-test"));
    }

    // Uses a plain controller: actuator endpoints enumerate every header, and Spring Security's
    // firewall rejects the one with line breaks (a real server never lets it through).
    @Test
    @WithMockUser(roles = "AUDITOR")
    void shouldReplaceInvalidIncomingRequestIds() throws Exception {
        String tooLong = String.join("", Collections.nCopies(65, "a"));
        for (String invalid : new String[]{"forged id\r\nX-Admin: true", "<script>", tooLong, ""}) {
            MvcResult result = mockMvc.perform(get("/api/audit/tracing-test/ok").header(RequestId.HEADER, invalid))
                    .andExpect(status().isOk())
                    .andReturn();

            assertThat(result.getResponse().getHeader(RequestId.HEADER)).matches(UUID_PATTERN);
        }
    }

    @Test
    @WithMockUser(roles = "AUDITOR")
    void shouldRepeatRequestIdInBodyOfNotFoundErrors() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/audit/tracing-test/items/" + UUID.randomUUID())
                        .header(RequestId.HEADER, "trace-404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.requestId", is("trace-404")))
                .andReturn();

        // The handler must not add a second copy of the header set by the filter.
        assertThat(result.getResponse().getHeaders(RequestId.HEADER)).containsExactly("trace-404");
    }

    @Test
    @WithMockUser(roles = "AUDITOR")
    void shouldRepeatRequestIdInBodyOfUnexpectedErrors() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/audit/tracing-test/boom")
                        .header(RequestId.HEADER, "trace-500"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.requestId", is("trace-500")))
                .andReturn();

        assertThat(result.getResponse().getHeaders(RequestId.HEADER)).containsExactly("trace-500");
    }

    @Test
    @WithMockUser(roles = "AUDITOR")
    void shouldRepeatGeneratedRequestIdInBodyOfBadRequestErrors() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/audit/tracing-test/items/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andReturn();

        String header = result.getResponse().getHeader(RequestId.HEADER);
        assertThat(header).matches(UUID_PATTERN);
        assertThat(result.getResponse().getContentAsString()).contains("\"requestId\":\"" + header + "\"");
    }

    // 401 and 403 are written by Spring Security, so these two prove the filter runs before it.
    @Test
    void shouldSetRequestIdOnUnauthorizedResponses() throws Exception {
        mockMvc.perform(get("/api/audit/tracing-test/boom").accept(MediaType.APPLICATION_JSON)
                        .header(RequestId.HEADER, "trace-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(RequestId.HEADER, "trace-401"));
    }

    @Test
    @WithMockUser(roles = "CITIZEN")
    void shouldSetRequestIdOnForbiddenResponses() throws Exception {
        mockMvc.perform(get("/api/audit/tracing-test/boom").header(RequestId.HEADER, "trace-403"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(RequestId.HEADER, "trace-403"));
    }

    @Test
    void shouldExposeRequestIdInMdcOnlyWhileServingTheRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PUBLIC_URL);
        request.addHeader(RequestId.HEADER, "trace-mdc");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInMdc = new AtomicReference<>();
        AtomicReference<String> seenInAttribute = new AtomicReference<>();

        new RequestIdFilter().doFilter(request, response, (req, res) -> {
            seenInMdc.set(RequestId.current().orElse(null));
            seenInAttribute.set(RequestId.from((HttpServletRequest) req));
        });

        assertThat(seenInMdc.get()).isEqualTo("trace-mdc");
        assertThat(seenInAttribute.get()).isEqualTo("trace-mdc");
        assertThat(MDC.get(RequestId.MDC_KEY)).isNull();
        assertThat(RequestId.current()).isEmpty();
    }

    // Test-only endpoints: the service has no controllers of its own yet. They hang from /api/audit
    // because SecurityConfiguration denies any other path.
    @RestController
    @RequestMapping("/api/audit/tracing-test")
    static class TracingTestController {

        @GetMapping("/ok")
        String ok() {
            return "ok";
        }

        @GetMapping("/items/{id}")
        String findItem(@PathVariable UUID id) {
            throw new ResourceNotFoundException("Item " + id + " not found");
        }

        @GetMapping("/boom")
        String boom() {
            throw new IllegalStateException("boom");
        }
    }
}
