package com.urbanpulse.security.token;

/**
 * Contract of the access tokens issued by the monolith for the microservices (ADR-17).
 *
 * <p>Every service that validates these tokens must use exactly these values. They are plain
 * constants so the class can be copied as-is into audit-service and context-service together
 * with {@link JwtValidation}.
 */
public final class TokenClaims {

    /** {@code iss}: the monolith is the only token issuer in this iteration. */
    public static final String ISSUER = "urbanpulse-monolith";

    /** {@code aud} of the audit microservice (F5). */
    public static final String AUDIENCE_AUDIT = "urbanpulse-audit";

    /** {@code aud} of the external context microservice (F4). */
    public static final String AUDIENCE_CONTEXT = "urbanpulse-context";

    /** User tokens: role of the user ({@code CITIZEN}, ..., {@code ADMIN}, {@code AUDITOR}). */
    public static final String ROLE = "role";

    /** Technical tokens: space-separated permissions of the calling service. */
    public static final String SCOPE = "scope";

    /** {@code sub} of the technical tokens: the monolith calling as a service, not as a user. */
    public static final String MONOLITH_SUBJECT = "urbanpulse-monolith";

    /** Permission of the monolith to read external context from F4. */
    public static final String SCOPE_CONTEXT_READ = "context:read";

    private TokenClaims() {
    }
}
