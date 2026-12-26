package com.urbanpulse.audit.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.security.TokenClaims;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import com.urbanpulse.audit.support.TestTokenKeys;
import com.urbanpulse.audit.tracing.RequestId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Without JWT_PUBLIC_KEY the service starts and stays healthy, but rejects every token (ADR-17).
// AbstractIntegrationTest leaves the key blank, so AuditEventConsumerTest also proves that events
// are still consumed in this situation.
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class MissingTokenKeyTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthIsUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void rejectsOtherwiseValidTokens() throws Exception {
        Instant now = Instant.now();
        String token = TestTokenKeys.sign(TestTokenKeys.MONOLITH, JwtClaimsSet.builder()
                .issuer(TokenClaims.ISSUER)
                .audience(Collections.singletonList(TokenClaims.AUDIENCE_AUDIT))
                .subject("auditor")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim(TokenClaims.ROLE, "ADMIN")
                .build());

        mockMvc.perform(get("/api/audit/events").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(RequestId.HEADER))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // The context may be cached from another test class, so the bean is created again to see its log.
    @Test
    void warnsWhenTheKeyIsMissing(CapturedOutput output) {
        new SecurityConfiguration(new ObjectMapper()).jwtDecoder(" ");

        assertThat(output).contains("WARN").contains("JWT_PUBLIC_KEY is not set");
    }

    @Test
    void malformedKeyStopsTheStartup() {
        SecurityConfiguration configuration = new SecurityConfiguration(new ObjectMapper());

        assertThatThrownBy(() -> configuration.jwtDecoder("not-a-key"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_PUBLIC_KEY");
    }
}
