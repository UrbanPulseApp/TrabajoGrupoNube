package com.urbanpulse.security.token;

/**
 * The monolith has no signing key configured, so it cannot issue access tokens. Mapped to
 * 503 by the global exception handler; the rest of the application keeps working.
 */
public class TokenIssuingUnavailableException extends RuntimeException {

    public TokenIssuingUnavailableException() {
        super("Access tokens for the microservices are not available right now.");
    }
}
