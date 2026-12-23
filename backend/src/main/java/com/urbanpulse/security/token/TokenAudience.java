package com.urbanpulse.security.token;

import com.urbanpulse.enums.Role;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Services that accept tokens from the monolith, and which users may obtain a token for each.
 *
 * <p>The monolith refuses to issue a user token to a role the target service would reject anyway
 * (least privilege, ADR-17): a citizen never holds an audit token, even a useless one.
 */
public enum TokenAudience {

    /** Audit microservice (F5): only AUDITOR and ADMIN read the audit log (ADR-37). */
    AUDIT(TokenClaims.AUDIENCE_AUDIT, EnumSet.of(Role.AUDITOR, Role.ADMIN)),

    /** External context microservice (F4): only the monolith calls it, with a technical token. */
    CONTEXT(TokenClaims.AUDIENCE_CONTEXT, EnumSet.noneOf(Role.class));

    private final String value;
    private final Set<Role> userRoles;

    TokenAudience(String value, Set<Role> userRoles) {
        this.value = value;
        this.userRoles = Collections.unmodifiableSet(userRoles);
    }

    /** Value of the {@code aud} claim. */
    public String getValue() {
        return value;
    }

    /** Returns {@code true} when a user with this role may obtain a token for this service. */
    public boolean acceptsUserRole(Role role) {
        return role != null && userRoles.contains(role);
    }

    /** Finds the audience by its {@code aud} value. */
    public static Optional<TokenAudience> fromValue(String value) {
        return Arrays.stream(values())
                .filter(audience -> audience.value.equals(value))
                .findFirst();
    }
}
