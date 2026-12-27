package com.urbanpulse.audit.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.urbanpulse.audit.messaging.AuditEventListener;
import com.urbanpulse.audit.security.TokenClaims;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import com.urbanpulse.audit.support.TestTokenKeys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.metrics.AutoConfigureMetrics;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Health probes and metrics (ADR-13) against the real database and broker.
// Spring Boot disables the metrics exporters in tests; @AutoConfigureMetrics enables Prometheus.
@AutoConfigureMockMvc
@AutoConfigureMetrics
class ActuatorEndpointsTest extends AbstractIntegrationTest {

    private static final String READINESS_URL = "/actuator/health/readiness";
    private static final String PROMETHEUS_URL = "/actuator/prometheus";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditEventListener listener;

    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void registerTokenKey(DynamicPropertyRegistry registry) {
        registry.add("urbanpulse.security.tokens.public-key",
                () -> TestTokenKeys.publicKeyBase64(TestTokenKeys.MONOLITH));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health", "/actuator/health/liveness", READINESS_URL})
    void healthIsUpWithoutTokenAndWithoutDetails(String url) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void onlyAdminSeesTheHealthDetails() throws Exception {
        mockMvc.perform(withToken(READINESS_URL, "AUDITOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components").doesNotExist());
        mockMvc.perform(withToken(READINESS_URL, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.length()").value(3))
                .andExpect(jsonPath("$.components.readinessState.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"))
                .andExpect(jsonPath("$.components.rabbit.status").value("UP"));
    }

    // Otherwise a database or broker failure would restart a healthy process.
    @Test
    void livenessDoesNotDependOnTheDatabaseOrTheBroker() throws Exception {
        mockMvc.perform(withToken("/actuator/health/liveness", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.length()").value(1))
                .andExpect(jsonPath("$.components.livenessState.status").value("UP"));
    }

    @Test
    void prometheusMetricsAreOnlyForAdmin() throws Exception {
        mockMvc.perform(get(PROMETHEUS_URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(withToken(PROMETHEUS_URL, "AUDITOR")).andExpect(status().isForbidden());
    }

    // The counters are created with their first event, so one is consumed before reading them.
    @Test
    void prometheusExposesTheConsumerMetrics() throws Exception {
        listener.onEvent(incidentReported());

        mockMvc.perform(withToken(PROMETHEUS_URL, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        containsString("audit_events_consumed_total{eventType=\"IncidentReported\",} 1.0")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*\\naudit_events_last_received_age_seconds \\d.*")));
    }

    private Message incidentReported() throws IOException {
        try (InputStream json = new ClassPathResource("contracts/incident-reported-v1.json").getInputStream()) {
            ObjectNode event = (ObjectNode) objectMapper.readTree(json);
            event.put("eventId", UUID.randomUUID().toString());
            return new Message(objectMapper.writeValueAsBytes(event), new MessageProperties());
        }
    }

    // Same claims as the user tokens issued by the monolith.
    private static MockHttpServletRequestBuilder withToken(String url, String role) {
        Instant now = Instant.now();
        String token = TestTokenKeys.sign(TestTokenKeys.MONOLITH, JwtClaimsSet.builder()
                .issuer(TokenClaims.ISSUER)
                .audience(Collections.singletonList(TokenClaims.AUDIENCE_AUDIT))
                .subject(UUID.randomUUID().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim(TokenClaims.ROLE, role)
                .build());
        return get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
