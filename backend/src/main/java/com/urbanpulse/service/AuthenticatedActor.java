package com.urbanpulse.service;

import com.urbanpulse.enums.Role;

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable snapshot of the authenticated user performing an action: its opaque
 * identifier and its role at the time the security context was resolved.
 */
public final class AuthenticatedActor {

    private final UUID id;
    private final Role role;

    public AuthenticatedActor(UUID id, Role role) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.role = Objects.requireNonNull(role, "role must not be null");
    }

    public UUID getId() {
        return id;
    }

    public Role getRole() {
        return role;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof AuthenticatedActor)) {
            return false;
        }
        AuthenticatedActor that = (AuthenticatedActor) other;
        return id.equals(that.id) && role == that.role;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, role);
    }

    @Override
    public String toString() {
        return "AuthenticatedActor{id=" + id + ", role=" + role + "}";
    }
}
