package com.urbanpulse.audit.config;

import com.urbanpulse.audit.security.TokenClaims;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import com.urbanpulse.audit.support.TestTokenKeys;
import com.urbanpulse.audit.tracing.RequestId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.security.KeyPair;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Token validation (ADR-17) and authorization by role (ADR-37) with real signed tokens.
// /api/audit has no endpoints yet, so an authorized request gets 404.
@AutoConfigureMockMvc
class SecurityConfigurationTest extends AbstractIntegrationTest {

    private static final String AUDIT_URL = "/api/audit/events";
    private static final Duration TTL = Duration.ofMinutes(5);

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void registerTokenKey(DynamicPropertyRegistry registry) {
        registry.add("urbanpulse.security.tokens.public-key",
                () -> TestTokenKeys.publicKeyBase64(TestTokenKeys.MONOLITH));
    }

    @Test
    void rejectsRequestsWithoutToken() throws Exception {
        expectUnauthorized(get(AUDIT_URL), AUDIT_URL);
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        // Issued 10 minutes ago with a 5-minute life: expired beyond the 60 s of clock skew.
        String token = token(TestTokenKeys.MONOLITH, TokenClaims.AUDIENCE_AUDIT, "ADMIN",
                Instant.now().minus(Duration.ofMinutes(10)));

        expectUnauthorized(withToken(AUDIT_URL, token), AUDIT_URL);
    }

    @Test
    void rejectsTokenForAnotherAudience() throws Exception {
        String token = token(TestTokenKeys.MONOLITH, TokenClaims.AUDIENCE_CONTEXT, "ADMIN", Instant.now());

        expectUnauthorized(withToken(AUDIT_URL, token), AUDIT_URL);
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() throws Exception {
        String token = token(TestTokenKeys.generate(), TokenClaims.AUDIENCE_AUDIT, "ADMIN", Instant.now());

        expectUnauthorized(withToken(AUDIT_URL, token), AUDIT_URL);
    }

    @Test
    void rejectsMalformedToken() throws Exception {
        expectUnauthorized(withToken(AUDIT_URL, "not-a-jwt"), AUDIT_URL);
    }

    @Test
    void forbidsRolesWithoutAccessToTheAudit() throws Exception {
        expectForbidden(withToken(AUDIT_URL, validToken("CITIZEN")), AUDIT_URL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AUDITOR", "ADMIN"})
    void allowsAuditorAndAdmin(String role) throws Exception {
        mockMvc.perform(withToken(AUDIT_URL, validToken(role)))
                .andExpect(status().isNotFound());
    }

    @Test
    void doesNotCreateSessions() throws Exception {
        assertThat(mockMvc.perform(withToken(AUDIT_URL, validToken("AUDITOR")))
                .andReturn().getRequest().getSession(false)).isNull();
    }

    // Would be 403 with CSRF protection enabled.
    @Test
    void doesNotRequireCsrfToken() throws Exception {
        mockMvc.perform(post(AUDIT_URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken("ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    // Only health is exposed over HTTP, so ADMIN gets 404 instead of the metrics.
    @Test
    void otherActuatorEndpointsRequireAdmin() throws Exception {
        String url = "/actuator/metrics";

        expectUnauthorized(get(url), url);
        expectForbidden(withToken(url, validToken("AUDITOR")), url);
        mockMvc.perform(withToken(url, validToken("ADMIN"))).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/swagger-ui/index.html"})
    void apiDocumentationIsPublic(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(status().isOk());
    }

    // /logout is included because Spring Security would handle it by default.
    @ParameterizedTest
    @ValueSource(strings = {"/", "/api/other", "/logout"})
    void anyOtherPathIsDeniedEvenToAdmin(String url) throws Exception {
        expectUnauthorized(get(url), url);
        expectForbidden(withToken(url, validToken("ADMIN")), url);
    }

    private void expectUnauthorized(MockHttpServletRequestBuilder request, String url) throws Exception {
        expectApiError(request, url, 401, "UNAUTHENTICATED");
    }

    private void expectForbidden(MockHttpServletRequestBuilder request, String url) throws Exception {
        expectApiError(request, url, 403, "FORBIDDEN");
    }

    private void expectApiError(MockHttpServletRequestBuilder request, String url, int status, String code)
            throws Exception {
        mockMvc.perform(request.header(RequestId.HEADER, "trace-security"))
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().stringValues(RequestId.HEADER, "trace-security"))
                .andExpect(jsonPath("$.type").value("https://api.urbanpulse.com/problems/" + code.toLowerCase()))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").value(url))
                .andExpect(jsonPath("$.requestId").value("trace-security"));
    }

    private static MockHttpServletRequestBuilder withToken(String url, String token) {
        return get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static String validToken(String role) {
        return token(TestTokenKeys.MONOLITH, TokenClaims.AUDIENCE_AUDIT, role, Instant.now());
    }

    // Same claims as the user tokens issued by the monolith.
    private static String token(KeyPair key, String audience, String role, Instant issuedAt) {
        return TestTokenKeys.sign(key, JwtClaimsSet.builder()
                .issuer(TokenClaims.ISSUER)
                .audience(Collections.singletonList(audience))
                .subject(UUID.randomUUID().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(TTL))
                .claim(TokenClaims.ROLE, role)
                .build());
    }
}
