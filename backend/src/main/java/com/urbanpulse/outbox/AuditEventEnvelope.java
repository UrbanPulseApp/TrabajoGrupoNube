package com.urbanpulse.outbox;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.urbanpulse.enums.Role;
import com.urbanpulse.service.AuthenticatedActor;

import java.time.Instant;
import java.util.UUID;

/**
 * Common envelope of every audit event (ADR-34). It is a contract with audit-service: its field
 * names are checked against the contract files in {@code src/test/resources/contracts}.
 */
@JsonPropertyOrder({"eventId", "eventType", "schemaVersion", "occurredAt", "incidentId", "actor",
        "correlationId", "payload"})
public final class AuditEventEnvelope {

    private final UUID eventId;
    private final String eventType;
    private final int schemaVersion;
    private final Instant occurredAt;
    private final UUID incidentId;
    private final Actor actor;
    private final String correlationId;
    private final Object payload;

    AuditEventEnvelope(UUID eventId, String eventType, int schemaVersion, Instant occurredAt, UUID incidentId,
                       Actor actor, String correlationId, Object payload) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.schemaVersion = schemaVersion;
        this.occurredAt = occurredAt;
        this.incidentId = incidentId;
        this.actor = actor;
        this.correlationId = correlationId;
        this.payload = payload;
    }

    public UUID getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    /** Null when nobody is authenticated. */
    public Actor getActor() {
        return actor;
    }

    /** X-Request-ID of the request that caused the event (ADR-21); null outside a request. */
    public String getCorrelationId() {
        return correlationId;
    }

    public Object getPayload() {
        return payload;
    }

    /** Who caused the event: only the user id and role, never the name or the email. */
    @JsonPropertyOrder({"actorId", "role"})
    public static final class Actor {

        private final UUID actorId;
        private final Role role;

        private Actor(UUID actorId, Role role) {
            this.actorId = actorId;
            this.role = role;
        }

        static Actor from(AuthenticatedActor actor) {
            return new Actor(actor.getId(), actor.getRole());
        }

        public UUID getActorId() {
            return actorId;
        }

        public Role getRole() {
            return role;
        }
    }
}
