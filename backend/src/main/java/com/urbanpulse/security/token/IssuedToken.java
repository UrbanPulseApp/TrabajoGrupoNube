package com.urbanpulse.security.token;

import java.time.Instant;
import java.util.Objects;

/**
 * A signed access token and its expiry. {@link #toString()} never prints the token value, so it
 * cannot leak into logs by accident (ADR-17).
 */
public final class IssuedToken {

    private final String value;
    private final Instant expiresAt;
    private final TokenAudience audience;

    public IssuedToken(String value, Instant expiresAt, TokenAudience audience) {
        this.value = Objects.requireNonNull(value, "value must not be null");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
        this.audience = Objects.requireNonNull(audience, "audience must not be null");
    }

    public String getValue() {
        return value;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public TokenAudience getAudience() {
        return audience;
    }

    @Override
    public String toString() {
        return "IssuedToken{audience=" + audience.getValue() + ", expiresAt=" + expiresAt + "}";
    }
}
