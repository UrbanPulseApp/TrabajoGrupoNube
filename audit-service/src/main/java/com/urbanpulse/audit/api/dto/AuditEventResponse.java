package com.urbanpulse.audit.api.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

// Audit event as returned by the query API. incidentId, the actor fields and correlationId are
// null when the event does not have them (see AuditEventEnvelope).
public class AuditEventResponse {

    private final UUID eventId;
    private final String eventType;
    private final int schemaVersion;
    private final UUID incidentId;
    private final UUID actorId;
    private final String actorRole;
    private final Instant occurredAt;
    private final Instant receivedAt;
    private final String correlationId;
    // Nested JSON, not an escaped string.
    private final JsonNode payload;

    public AuditEventResponse(UUID eventId, String eventType, int schemaVersion, UUID incidentId,
                              UUID actorId, String actorRole, Instant occurredAt, Instant receivedAt,
                              String correlationId, JsonNode payload) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.schemaVersion = schemaVersion;
        this.incidentId = incidentId;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.occurredAt = occurredAt;
        this.receivedAt = receivedAt;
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

    public UUID getIncidentId() {
        return incidentId;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public JsonNode getPayload() {
        return payload;
    }
}
