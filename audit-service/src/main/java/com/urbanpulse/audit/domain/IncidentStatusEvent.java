package com.urbanpulse.audit.domain;

import java.time.Instant;
import java.util.UUID;

// Stored event that moves an incident to a new status, as needed to replay its history.
public class IncidentStatusEvent {

    private final UUID eventId;
    private final String status;
    private final Instant occurredAt;

    public IncidentStatusEvent(UUID eventId, String status, Instant occurredAt) {
        this.eventId = eventId;
        this.status = status;
        this.occurredAt = occurredAt;
    }

    public UUID getEventId() {
        return eventId;
    }

    public String getStatus() {
        return status;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
