package com.urbanpulse.security.token;

import com.urbanpulse.enums.Role;
import com.urbanpulse.service.AuthenticatedActor;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Technical identity of the monolith (ADR-17): token reuse and renewal, the interceptor of the
 * F4 client, and the behaviour of the issuer without a key or with a role that is not allowed.
 */
class ServiceTokenProviderTest {

    private static final Duration TTL = Duration.ofMinutes(5);
    private static final String CONTEXT_URL = "http://context-service:8083/api/context";

    private final MutableClock clock = new MutableClock(Instant.now());
    private final AccessTokenIssuer issuer = new AccessTokenIssuer(
            () -> Optional.of(TestTokenKeys.privateKey(TestTokenKeys.MONOLITH)), TTL, TTL, clock);
    private final ServiceTokenProvider provider = new ServiceTokenProvider(issuer, clock);

    @Test
    void shouldReuseTechnicalTokenWhileItIsValid() {
        String first = provider.tokenFor(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ);
        clock.advance(Duration.ofMinutes(4));

        assertThat(provider.tokenFor(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ)).isEqualTo(first);
    }

    @Test
    void shouldRenewTechnicalTokenShortlyBeforeItExpires() {
        String first = provider.tokenFor(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ);
        clock.advance(TTL.minus(ServiceTokenProvider.RENEW_BEFORE_EXPIRY));

        assertThat(provider.tokenFor(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ)).isNotEqualTo(first);
    }

    @Test
    void shouldAddTechnicalTokenOnlyToTheClientItIsRegisteredOn() {
        RestTemplate contextClient = new RestTemplate();
        contextClient.getInterceptors().add(new ServiceAuthorizationInterceptor(
                provider, TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ));
        MockRestServiceServer server = MockRestServiceServer.bindTo(contextClient).build();
        String expected = "Bearer " + provider.tokenFor(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ);

        server.expect(requestTo(CONTEXT_URL))
                .andExpect(header(HttpHeaders.AUTHORIZATION, expected))
                .andRespond(withSuccess());
        contextClient.getForObject(CONTEXT_URL, String.class);
        server.verify();

        // The token produced is a valid technical token for F4.
        Jwt jwt = JwtValidation.decoder(TestTokenKeys.publicKeyBase64(TestTokenKeys.MONOLITH), TokenClaims.AUDIENCE_CONTEXT)
                .decode(expected.substring("Bearer ".length()));
        assertThat(jwt.getSubject()).isEqualTo(TokenClaims.MONOLITH_SUBJECT);
    }

    @Test
    void shouldNotOverwriteAuthorizationSetByTheCaller() {
        RestTemplate contextClient = new RestTemplate();
        contextClient.getInterceptors().add(new ServiceAuthorizationInterceptor(
                provider, TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ));
        MockRestServiceServer server = MockRestServiceServer.bindTo(contextClient).build();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("explicit");

        server.expect(requestTo(CONTEXT_URL))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer explicit"))
                .andRespond(withSuccess());
        contextClient.exchange(CONTEXT_URL, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        server.verify();
    }

    @Test
    void shouldReportUnavailableWhenNoKeyIsConfigured() {
        AccessTokenIssuer withoutKey = new AccessTokenIssuer(Optional::empty, TTL, TTL, clock);

        assertThatThrownBy(() -> withoutKey.issueServiceToken(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ))
                .isInstanceOf(TokenIssuingUnavailableException.class);
    }

    @Test
    void shouldNeverIssueUserTokenForARoleTheServiceRejects() {
        assertThatThrownBy(() -> issuer.issueUserToken(
                new AuthenticatedActor(UUID.randomUUID(), Role.CITIZEN), TokenAudience.AUDIT))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void shouldNotPrintTokenValue() {
        IssuedToken token = issuer.issueServiceToken(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ);

        assertThat(token.toString()).doesNotContain(token.getValue());
    }

    /** Clock that the test moves forward to simulate the passing of time. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
