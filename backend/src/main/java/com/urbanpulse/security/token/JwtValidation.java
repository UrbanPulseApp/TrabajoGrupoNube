package com.urbanpulse.security.token;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Reference validation of the monolith's access tokens for the microservices (ADR-17).
 *
 * <p>The monolith does not validate these tokens itself. This class is the contract that
 * audit-service and context-service copy, together with {@link TokenClaims} and {@link RsaKeys},
 * and the monolith's tests prove it against real issued tokens. Typical use in a service:
 *
 * <pre>
 * &#64;Bean
 * JwtDecoder jwtDecoder(&#64;Value("${JWT_PUBLIC_KEY}") String publicKeys) {
 *     return JwtValidation.decoder(publicKeys, TokenClaims.AUDIENCE_AUDIT);
 * }
 *
 * http.authorizeRequests()
 *         .antMatchers("/actuator/health").permitAll()
 *         .antMatchers("/api/audit/**").hasAnyRole("AUDITOR", "ADMIN")
 *         .anyRequest().denyAll()
 *     .and()
 *     .oauth2ResourceServer().jwt()
 *         .jwtAuthenticationConverter(JwtValidation.authenticationConverter());
 * </pre>
 *
 * <p>What is checked: RS256 signature with one of the configured public keys (chosen by
 * {@code kid}), {@code iss}, {@code aud}, {@code exp} and {@code nbf} (60 s of clock skew).
 * Roles and scopes become authorities ({@code ROLE_AUDITOR}, {@code SCOPE_context:read}); each
 * endpoint must still require the right one.
 */
public final class JwtValidation {

    private JwtValidation() {
    }

    /**
     * Builds the decoder of a service.
     *
     * @param publicKeys       value of {@code JWT_PUBLIC_KEY}: one key, or several separated by
     *                         commas while a key is being rotated (Base64 DER or PEM)
     * @param expectedAudience {@code aud} of this service, e.g. {@link TokenClaims#AUDIENCE_AUDIT}
     */
    public static JwtDecoder decoder(String publicKeys, String expectedAudience) {
        List<JWK> keys = new ArrayList<>();
        for (String encoded : publicKeys.split(",")) {
            if (!encoded.trim().isEmpty()) {
                keys.add(toJwk(encoded));
            }
        }
        if (keys.isEmpty()) {
            throw new IllegalStateException("JWT_PUBLIC_KEY must contain at least one RSA public key");
        }

        DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256,
                new ImmutableJWKSet<>(new JWKSet(keys))));

        NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(TokenClaims.ISSUER),
                audienceValidator(expectedAudience)));
        return decoder;
    }

    /** Rejects tokens whose {@code aud} does not include the given service. */
    public static OAuth2TokenValidator<Jwt> audienceValidator(String expectedAudience) {
        OAuth2Error error = new OAuth2Error("invalid_token",
                "The token is not intended for " + expectedAudience, null);
        return jwt -> jwt.getAudience() != null && jwt.getAudience().contains(expectedAudience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(error);
    }

    /**
     * Maps the claims to authorities: {@code role} → {@code ROLE_<role>} (user tokens) and
     * {@code scope} → {@code SCOPE_<scope>} (technical tokens). The principal name is {@code sub}.
     */
    public static JwtAuthenticationConverter authenticationConverter() {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
            String role = jwt.getClaimAsString(TokenClaims.ROLE);
            if (role != null && !role.trim().isEmpty()) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role.trim()));
            }
            return authorities;
        });
        return converter;
    }

    private static JWK toJwk(String encoded) {
        try {
            return new RSAKey.Builder(RsaKeys.parsePublicKey(encoded)).keyIDFromThumbprint().build();
        } catch (JOSEException ex) {
            throw new IllegalStateException("Cannot compute the key id of a JWT public key", ex);
        }
    }
}
