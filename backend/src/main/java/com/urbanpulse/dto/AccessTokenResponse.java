package com.urbanpulse.dto;

import java.time.Instant;

/**
 * User access token for a microservice. The SPA keeps it in memory only and sends it as
 * {@code Authorization: Bearer <accessToken>} (ADR-17).
 */
public class AccessTokenResponse {

    private final String accessToken;
    private final String tokenType;
    private final long expiresIn;
    private final Instant expiresAt;
    private final String audience;

    public AccessTokenResponse(String accessToken, long expiresIn, Instant expiresAt, String audience) {
        this.accessToken = accessToken;
        this.tokenType = "Bearer";
        this.expiresIn = expiresIn;
        this.expiresAt = expiresAt;
        this.audience = audience;
    }

    public String getAccessToken() { return accessToken; }
    public String getTokenType() { return tokenType; }
    /** Seconds until the token expires. */
    public long getExpiresIn() { return expiresIn; }
    public Instant getExpiresAt() { return expiresAt; }
    public String getAudience() { return audience; }
}
