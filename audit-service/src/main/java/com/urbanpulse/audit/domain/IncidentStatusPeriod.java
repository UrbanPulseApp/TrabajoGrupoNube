package com.urbanpulse.audit.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

// Time an incident spent in one status: a row of incident_status_history (ADR-36).
// The exit fields are null while the incident is still in the status.
public class IncidentStatusPeriod {

    private final UUID incidentId;
    private final String status;
    private final Instant enteredAt;
    private final UUID enteredEventId;
    private Instant exitedAt;
    private UUID exitedEventId;

    public IncidentStatusPeriod(UUID incidentId, IncidentStatusEvent enteredBy) {
        this.incidentId = incidentId;
        this.status = enteredBy.getStatus();
        this.enteredAt = enteredBy.getOccurredAt();
        this.enteredEventId = enteredBy.getEventId();
    }

    public void close(IncidentStatusEvent exitedBy) {
        this.exitedAt = exitedBy.getOccurredAt();
        this.exitedEventId = exitedBy.getEventId();
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public String getStatus() {
        return status;
    }

    public Instant getEnteredAt() {
        return enteredAt;
    }

    public UUID getEnteredEventId() {
        return enteredEventId;
    }

    public Instant getExitedAt() {
        return exitedAt;
    }

    public UUID getExitedEventId() {
        return exitedEventId;
    }

    public Long getDurationSeconds() {
        return exitedAt == null ? null : Duration.between(enteredAt, exitedAt).getSeconds();
    }
}
