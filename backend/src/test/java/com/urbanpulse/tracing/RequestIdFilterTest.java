package com.urbanpulse.tracing;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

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
 * Verifies the X-Request-ID contract of ADR-21: every response carries the header, a valid
 * incoming id is reused, an invalid one is replaced, and error bodies repeat the same value.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RequestIdFilterTest {

    private static final String UUID_PATTERN =
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldGenerateRequestIdOnSuccessfulResponses() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/incidents"))
                .andExpect(status().isOk())
                .andReturn();

        List<String> values = result.getResponse().getHeaders(RequestId.HEADER);
        assertThat(values).hasSize(1);
        assertThat(values.get(0)).matches(UUID_PATTERN);
    }

    @Test
    void shouldReuseValidIncomingRequestId() throws Exception {
        mockMvc.perform(get("/api/incidents").header(RequestId.HEADER, "k6-run_42.load-test"))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestId.HEADER, "k6-run_42.load-test"));
    }

    @Test
    void shouldReplaceInvalidIncomingRequestIds() throws Exception {
        String tooLong = String.join("", Collections.nCopies(65, "a"));
        for (String invalid : new String[]{"forged id\r\nX-Admin: true", "<script>", tooLong, ""}) {
            MvcResult result = mockMvc.perform(get("/api/incidents").header(RequestId.HEADER, invalid))
                    .andExpect(status().isOk())
                    .andReturn();

            assertThat(result.getResponse().getHeader(RequestId.HEADER)).matches(UUID_PATTERN);
        }
    }

    @Test
    void shouldRepeatRequestIdInBodyOfApplicationErrors() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/incidents/" + UUID.randomUUID())
                        .header(RequestId.HEADER, "trace-404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.requestId", is("trace-404")))
                .andReturn();

        // The handler must not add a second copy of the header set by the filter.
        assertThat(result.getResponse().getHeaders(RequestId.HEADER)).containsExactly("trace-404");
    }

    @Test
    void shouldRepeatGeneratedRequestIdInBodyOfValidationErrors() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/incidents/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andReturn();

        String header = result.getResponse().getHeader(RequestId.HEADER);
        assertThat(header).matches(UUID_PATTERN);
        assertThat(result.getResponse().getContentAsString()).contains("\"requestId\":\"" + header + "\"");
    }

    @Test
    void shouldRepeatRequestIdInBodyOfUnauthorizedResponses() throws Exception {
        mockMvc.perform(get("/api/notifications").header(RequestId.HEADER, "trace-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(RequestId.HEADER, "trace-401"))
                .andExpect(jsonPath("$.requestId", is("trace-401")));
    }

    @Test
    @WithMockUser(roles = "CITIZEN")
    void shouldRepeatRequestIdInBodyOfForbiddenResponses() throws Exception {
        mockMvc.perform(get("/api/admin/users").header(RequestId.HEADER, "trace-403"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(RequestId.HEADER, "trace-403"))
                .andExpect(jsonPath("$.requestId", is("trace-403")));
    }

    @Test
    void shouldExposeRequestIdInMdcOnlyWhileServingTheRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/incidents");
        request.addHeader(RequestId.HEADER, "trace-mdc");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInMdc = new AtomicReference<>();
        AtomicReference<String> seenInAttribute = new AtomicReference<>();

        new RequestIdFilter().doFilter(request, response, (req, res) -> {
            seenInMdc.set(RequestId.current().orElse(null));
            seenInAttribute.set(RequestId.from((javax.servlet.http.HttpServletRequest) req));
        });

        assertThat(seenInMdc.get()).isEqualTo("trace-mdc");
        assertThat(seenInAttribute.get()).isEqualTo("trace-mdc");
        assertThat(MDC.get(RequestId.MDC_KEY)).isNull();
        assertThat(RequestId.current()).isEmpty();
    }
}
