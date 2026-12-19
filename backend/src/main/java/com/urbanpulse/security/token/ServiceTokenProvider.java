package com.urbanpulse.security.token;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Technical tokens of the monolith (its identity as a service, ADR-17), reused while they are
 * valid instead of signing a new one on every remote call.
 *
 * <p>A token is renewed when less than {@link #RENEW_BEFORE_EXPIRY} of its life remains, so it
 * never expires while the request travels to the other service.
 */
@Component
public class ServiceTokenProvider {

    static final Duration RENEW_BEFORE_EXPIRY = Duration.ofSeconds(30);

    private final AccessTokenIssuer issuer;
    private final Clock clock;
    private final Map<String, IssuedToken> cache = new ConcurrentHashMap<>();

    @Autowired
    public ServiceTokenProvider(AccessTokenIssuer issuer) {
        this(issuer, Clock.systemUTC());
    }

    ServiceTokenProvider(AccessTokenIssuer issuer, Clock clock) {
        this.issuer = issuer;
        this.clock = clock;
    }

    /**
     * Returns a valid technical token for the given service and scope.
     *
     * @throws TokenIssuingUnavailableException when no signing key is configured; the caller
     *                                          applies its fallback (ADR-33)
     */
    public String tokenFor(TokenAudience audience, String scope) {
        String key = audience.getValue() + ' ' + scope;
        IssuedToken token = cache.compute(key, (ignored, current) ->
                current != null && stillUsable(current) ? current : issuer.issueServiceToken(audience, scope));
        return token.getValue();
    }

    private boolean stillUsable(IssuedToken token) {
        return Instant.now(clock).plus(RENEW_BEFORE_EXPIRY).isBefore(token.getExpiresAt());
    }
}
