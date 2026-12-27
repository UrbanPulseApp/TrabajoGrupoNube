package com.urbanpulse.audit.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

// Common envelope of every audit event published by the monolith (ADR-34).
// Adding fields does not change schemaVersion, so unknown ones are ignored.
@JsonIgnoreProperties(ignoreUnknown = true)
public class AuditEventEnvelope {

    // Unique per event; used to discard duplicate deliveries (ADR-35).
    private UUID eventId;
    // Free text on purpose: unknown types are stored too. See AuditEventTypes.
    private String eventType;
    private int schemaVersion;
    // UTC, ISO-8601.
    private Instant occurredAt;
    // Null for account events.
    private UUID incidentId;
    // Null when there is no authenticated user, e.g. imported history.
    private EventActor actor;
    // X-Request-ID of the request that caused the event (ADR-21); null outside a request.
    private String correlationId;
    // Data specific to each event type.
    private JsonNode payload;

    public AuditEventEnvelope() {
    }

    public UUID getEventId() {
        return eventId;
    }

    public void setEventId(UUID eventId) {
        this.eventId = eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public void setIncidentId(UUID incidentId) {
        this.incidentId = incidentId;
    }

    public EventActor getActor() {
        return actor;
    }

    public void setActor(EventActor actor) {
        this.actor = actor;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public JsonNode getPayload() {
        return payload;
    }

    public void setPayload(JsonNode payload) {
        this.payload = payload;
    }
}
