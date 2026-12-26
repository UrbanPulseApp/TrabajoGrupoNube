package com.urbanpulse.audit.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.UUID;

// Who caused an event (ADR-34): only the user id and role, never the name or email.
@JsonIgnoreProperties(ignoreUnknown = true)
public class EventActor {

    private UUID actorId;
    private String role;

    public EventActor() {
    }

    public EventActor(UUID actorId, String role) {
        this.actorId = actorId;
        this.role = role;
    }

    public UUID getActorId() {
        return actorId;
    }

    public void setActorId(UUID actorId) {
        this.actorId = actorId;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }
}
