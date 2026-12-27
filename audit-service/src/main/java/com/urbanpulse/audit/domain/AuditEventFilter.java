package com.urbanpulse.audit.domain;

import java.time.Instant;
import java.util.UUID;

// Optional criteria to search audit events, combined with AND. A null value does not filter.
public class AuditEventFilter {

    private final String eventType;
    private final UUID actorId;
    private final String actorRole;
    private final UUID incidentId;
    // Range over occurredAt, both ends included.
    private final Instant from;
    private final Instant to;

    public AuditEventFilter(String eventType, UUID actorId, String actorRole, UUID incidentId,
                            Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("from no puede ser posterior a to");
        }
        this.eventType = eventType;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.incidentId = incidentId;
        this.from = from;
        this.to = to;
    }

    public static AuditEventFilter byIncident(UUID incidentId) {
        return new AuditEventFilter(null, null, null, incidentId, null, null);
    }

    public String getEventType() {
        return eventType;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public Instant getFrom() {
        return from;
    }

    public Instant getTo() {
        return to;
    }
}
