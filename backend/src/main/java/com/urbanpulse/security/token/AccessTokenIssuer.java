package com.urbanpulse.security.token;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.urbanpulse.service.AuthenticatedActor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.interfaces.RSAPrivateCrtKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Issues the signed access tokens of ADR-17 (RS256).
 *
 * <ul>
 *   <li><b>User tokens</b>: obtained by the SPA with its session to call a microservice
 *       (today, the audit service). Claims: {@code sub} = user UUID, {@code role}.</li>
 *   <li><b>Technical tokens</b>: used by the monolith itself to call a microservice
 *       (today, the context service). Claims: {@code sub} = {@code urbanpulse-monolith},
 *       {@code scope}. They never carry a user identity.</li>
 * </ul>
 *
 * <p>Every token has {@code iss}, a single {@code aud}, {@code iat}, {@code exp} and a random
 * {@code jti}. The header carries {@code kid}, the RFC 7638 thumbprint of the public key, so the
 * services can hold several public keys while a key is being rotated.
 */
@Service
public class AccessTokenIssuer {

    private final TokenSigningKeySource keySource;
    private final Duration userTokenTtl;
    private final Duration serviceTokenTtl;
    private final Clock clock;

    // Built on first use from the configured key; volatile for safe publication between threads.
    private volatile SigningContext signingContext;

    @Autowired
    public AccessTokenIssuer(TokenSigningKeySource keySource,
                             @Value("${urbanpulse.security.tokens.user-token-ttl:5m}") Duration userTokenTtl,
                             @Value("${urbanpulse.security.tokens.service-token-ttl:5m}") Duration serviceTokenTtl) {
        this(keySource, userTokenTtl, serviceTokenTtl, Clock.systemUTC());
    }

    AccessTokenIssuer(TokenSigningKeySource keySource, Duration userTokenTtl,
                      Duration serviceTokenTtl, Clock clock) {
        this.keySource = keySource;
        this.userTokenTtl = userTokenTtl;
        this.serviceTokenTtl = serviceTokenTtl;
        this.clock = clock;
    }

    /**
     * Issues a token so that the given user can call a microservice.
     *
     * @throws AccessDeniedException when the user's role is not accepted by that service
     */
    public IssuedToken issueUserToken(AuthenticatedActor actor, TokenAudience audience) {
        if (!audience.acceptsUserRole(actor.getRole())) {
            throw new AccessDeniedException("Role " + actor.getRole() + " cannot obtain a token for "
                    + audience.getValue());
        }
        return issue(actor.getId().toString(), audience, userTokenTtl,
                claims -> claims.claim(TokenClaims.ROLE, actor.getRole().name()));
    }

    /** Issues a technical token for the monolith's own calls to a microservice. */
    public IssuedToken issueServiceToken(TokenAudience audience, String scope) {
        return issue(TokenClaims.MONOLITH_SUBJECT, audience, serviceTokenTtl,
                claims -> claims.claim(TokenClaims.SCOPE, scope));
    }

    private IssuedToken issue(String subject, TokenAudience audience, Duration ttl,
                              Consumer<JwtClaimsSet.Builder> extraClaims) {
        SigningContext context = signingContext();
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);

        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(TokenClaims.ISSUER)
                .subject(subject)
                .audience(Collections.singletonList(audience.getValue()))
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString());
        extraClaims.accept(claims);

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                .type("JWT")
                .keyId(context.keyId)
                .build();
        String value = context.encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new IssuedToken(value, expiresAt, audience);
    }

    private SigningContext signingContext() {
        SigningContext context = signingContext;
        if (context == null) {
            RSAPrivateCrtKey privateKey = keySource.privateKey().orElseThrow(TokenIssuingUnavailableException::new);
            context = new SigningContext(privateKey);
            signingContext = context;
        }
        return context;
    }

    /** Encoder and key id derived once from the private key. */
    private static final class SigningContext {
        private final JwtEncoder encoder;
        private final String keyId;

        SigningContext(RSAPrivateCrtKey privateKey) {
            try {
                RSAKey jwk = new RSAKey.Builder(RsaKeys.publicKeyOf(privateKey))
                        .privateKey(privateKey)
                        .keyIDFromThumbprint()
                        .build();
                this.keyId = jwk.getKeyID();
                this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
            } catch (JOSEException ex) {
                throw new IllegalStateException("Cannot prepare the token signing key", ex);
            }
        }
    }
}
