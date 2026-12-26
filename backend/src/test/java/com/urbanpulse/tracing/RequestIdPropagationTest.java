package com.urbanpulse.tracing;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Verifies that REST clients built with Spring's RestTemplateBuilder forward the current
 * X-Request-ID to other services (ADR-21), as the external context client of #127 will.
 */
@SpringBootTest
@ActiveProfiles("test")
class RequestIdPropagationTest {

    private static final String CONTEXT_URL = "http://context-service/api/context";

    @Autowired
    private RestTemplateBuilder restTemplateBuilder;

    private RestTemplate restTemplate;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        restTemplate = restTemplateBuilder.build();
        server = MockRestServiceServer.bindTo(restTemplate).build();
    }

    @AfterEach
    void clearMdc() {
        MDC.remove(RequestId.MDC_KEY);
    }

    @Test
    void shouldForwardCurrentRequestIdToOutgoingCalls() {
        MDC.put(RequestId.MDC_KEY, "trace-outgoing");
        server.expect(requestTo(CONTEXT_URL))
                .andExpect(header(RequestId.HEADER, "trace-outgoing"))
                .andRespond(withSuccess());

        restTemplate.getForObject(CONTEXT_URL, String.class);

        server.verify();
    }

    @Test
    void shouldKeepRequestIdSetExplicitlyByTheCaller() {
        MDC.put(RequestId.MDC_KEY, "trace-outgoing");
        HttpHeaders headers = new HttpHeaders();
        headers.set(RequestId.HEADER, "explicit-id");
        server.expect(requestTo(CONTEXT_URL))
                .andExpect(header(RequestId.HEADER, "explicit-id"))
                .andRespond(withSuccess());

        restTemplate.exchange(CONTEXT_URL, HttpMethod.GET, new HttpEntity<>(headers), String.class);

        server.verify();
    }

    @Test
    void shouldNotAddHeaderOutsideAnHttpRequest() {
        server.expect(requestTo(CONTEXT_URL))
                .andExpect(headerDoesNotExist(RequestId.HEADER))
                .andRespond(withSuccess());

        restTemplate.getForObject(CONTEXT_URL, String.class);

        server.verify();
    }
}
