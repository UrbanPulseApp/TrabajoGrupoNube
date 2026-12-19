package com.urbanpulse.security.token;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.urbanpulse.enums.Role;
import com.urbanpulse.service.AuthenticatedActor;
import org.junit.jupiter.api.Test;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the reference validation that the microservices copy (ADR-17) against tokens really
 * issued by the monolith: valid tokens pass, and expired, forged, misdirected or tampered tokens,
 * and users without the required role, are rejected.
 */
class JwtValidationTest {

    private static final Duration TTL = Duration.ofMinutes(5);

    private final KeyPair monolithKey = TestTokenKeys.MONOLITH;
    private final AccessTokenIssuer issuer = issuerAt(Clock.systemUTC(), monolithKey);
    private final JwtDecoder auditDecoder =
            JwtValidation.decoder(TestTokenKeys.publicKeyBase64(monolithKey), TokenClaims.AUDIENCE_AUDIT);

    @Test
    void shouldAcceptValidUserTokenAndMapItsRole() {
        UUID userId = UUID.randomUUID();
        String token = issuer.issueUserToken(new AuthenticatedActor(userId, Role.AUDITOR), TokenAudience.AUDIT).getValue();

        Jwt jwt = auditDecoder.decode(token);
        Authentication authentication = JwtValidation.authenticationConverter().convert(jwt);

        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsString(TokenClaims.ROLE)).isEqualTo("AUDITOR");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo(TokenClaims.ISSUER);
        assertThat(jwt.getAudience()).containsExactly(TokenClaims.AUDIENCE_AUDIT);
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(TTL);
        assertThat(jwt.getHeaders()).containsKey("kid");
        assertThat(authentication.getName()).isEqualTo(userId.toString());
        assertThat(authorities(authentication)).contains("ROLE_AUDITOR");
        assertThat(isAllowedInAudit(authentication)).isTrue();
    }

    @Test
    void shouldRejectExpiredToken() {
        // Issued 10 minutes ago with a 5-minute life: expired beyond the 60 s of clock skew.
        Clock tenMinutesAgo = Clock.fixed(Instant.now().minus(Duration.ofMinutes(10)), ZoneOffset.UTC);
        String token = issuerAt(tenMinutesAgo, monolithKey)
                .issueUserToken(new AuthenticatedActor(UUID.randomUUID(), Role.ADMIN), TokenAudience.AUDIT).getValue();

        assertThatThrownBy(() -> auditDecoder.decode(token))
                .isInstanceOf(JwtException.class)
                .hasMessageMatching("(?is).*expired.*");
    }

    @Test
    void shouldRejectTokenSignedWithAnotherKey() {
        String forged = issuerAt(Clock.systemUTC(), TestTokenKeys.generate())
                .issueUserToken(new AuthenticatedActor(UUID.randomUUID(), Role.ADMIN), TokenAudience.AUDIT).getValue();

        assertThatThrownBy(() -> auditDecoder.decode(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void shouldRejectTamperedToken() {
        String token = issuer.issueUserToken(new AuthenticatedActor(UUID.randomUUID(), Role.AUDITOR), TokenAudience.AUDIT).getValue();
        String[] parts = token.split("\\.");
        // Replace the payload with one claiming ADMIN, keeping the original signature.
        String tamperedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"iss\":\"" + TokenClaims.ISSUER + "\",\"aud\":[\"" + TokenClaims.AUDIENCE_AUDIT
                        + "\"],\"sub\":\"x\",\"role\":\"ADMIN\",\"exp\":" + (Instant.now().getEpochSecond() + 300) + "}")
                        .getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> auditDecoder.decode(parts[0] + "." + tamperedPayload + "." + parts[2]))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void shouldRejectUnsignedToken() {
        String unsigned = new PlainJWT(new JWTClaimsSet.Builder()
                .issuer(TokenClaims.ISSUER)
                .audience(TokenClaims.AUDIENCE_AUDIT)
                .subject("attacker")
                .claim(TokenClaims.ROLE, "ADMIN")
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build()).serialize();

        assertThatThrownBy(() -> auditDecoder.decode(unsigned)).isInstanceOf(JwtException.class);
    }

    @Test
    void shouldRejectTokenForAnotherAudience() {
        // A technical token for the context service must not open the audit service.
        String contextToken = issuer.issueServiceToken(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ).getValue();

        assertThatThrownBy(() -> auditDecoder.decode(contextToken))
                .isInstanceOf(JwtException.class)
                .hasMessageContaining(TokenClaims.AUDIENCE_AUDIT);
    }

    @Test
    void shouldRejectTokenFromAnotherIssuer() {
        String token = TestTokenKeys.sign(monolithKey, validClaims("ADMIN").issuer("someone-else").build());

        assertThatThrownBy(() -> auditDecoder.decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void shouldDenyAuditAccessToValidTokenWithInsufficientRole() {
        // Correctly signed and addressed, but the role is not allowed: the endpoint must refuse it.
        String token = TestTokenKeys.sign(monolithKey, validClaims("CITIZEN").build());

        Authentication authentication = JwtValidation.authenticationConverter().convert(auditDecoder.decode(token));

        assertThat(authorities(authentication)).containsExactly("ROLE_CITIZEN");
        assertThat(isAllowedInAudit(authentication)).isFalse();
    }

    @Test
    void shouldAcceptTechnicalTokenWithScopeAndNoRole() {
        JwtDecoder contextDecoder = JwtValidation.decoder(
                TestTokenKeys.publicKeyBase64(monolithKey), TokenClaims.AUDIENCE_CONTEXT);
        String token = issuer.issueServiceToken(TokenAudience.CONTEXT, TokenClaims.SCOPE_CONTEXT_READ).getValue();

        Jwt jwt = contextDecoder.decode(token);
        Authentication authentication = JwtValidation.authenticationConverter().convert(jwt);

        assertThat(jwt.getSubject()).isEqualTo(TokenClaims.MONOLITH_SUBJECT);
        assertThat(jwt.hasClaim(TokenClaims.ROLE)).isFalse();
        assertThat(authorities(authentication)).containsExactly("SCOPE_" + TokenClaims.SCOPE_CONTEXT_READ);
    }

    @Test
    void shouldAcceptBothKeysDuringRotation() {
        KeyPair newKey = TestTokenKeys.generate();
        String oldToken = issuer.issueUserToken(new AuthenticatedActor(UUID.randomUUID(), Role.ADMIN), TokenAudience.AUDIT).getValue();
        String newToken = issuerAt(Clock.systemUTC(), newKey)
                .issueUserToken(new AuthenticatedActor(UUID.randomUUID(), Role.ADMIN), TokenAudience.AUDIT).getValue();

        JwtDecoder duringRotation = JwtValidation.decoder(
                TestTokenKeys.publicKeyBase64(monolithKey) + "," + TestTokenKeys.publicKeyBase64(newKey),
                TokenClaims.AUDIENCE_AUDIT);

        assertThat(duringRotation.decode(oldToken).getClaimAsString(TokenClaims.ROLE)).isEqualTo("ADMIN");
        assertThat(duringRotation.decode(newToken).getClaimAsString(TokenClaims.ROLE)).isEqualTo("ADMIN");
        assertThatThrownBy(() -> auditDecoder.decode(newToken)).isInstanceOf(JwtException.class);
    }

    private static AccessTokenIssuer issuerAt(Clock clock, KeyPair keyPair) {
        return new AccessTokenIssuer(() -> Optional.of(TestTokenKeys.privateKey(keyPair)), TTL, TTL, clock);
    }

    private static JwtClaimsSet.Builder validClaims(String role) {
        Instant now = Instant.now();
        return JwtClaimsSet.builder()
                .issuer(TokenClaims.ISSUER)
                .audience(Collections.singletonList(TokenClaims.AUDIENCE_AUDIT))
                .subject(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plus(TTL))
                .claim(TokenClaims.ROLE, role);
    }

    private static List<String> authorities(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());
    }

    /** The rule every audit endpoint applies (ADR-37): AUDITOR or ADMIN. */
    private static boolean isAllowedInAudit(Authentication authentication) {
        return AuthorityAuthorizationManager.<Object>hasAnyRole("AUDITOR", "ADMIN")
                .check(() -> authentication, new Object())
                .isGranted();
    }
}
