package com.urbanpulse.outbox;

import com.urbanpulse.enums.IncidentStatus;

/** Data of {@link AuditEventTypes#INCIDENT_STATUS_CHANGED} (ADR-34). */
public final class IncidentStatusChangedPayload {

    private final IncidentStatus previousStatus;
    private final IncidentStatus newStatus;
    private final String reason;

    public IncidentStatusChangedPayload(IncidentStatus previousStatus, IncidentStatus newStatus, String reason) {
        this.previousStatus = previousStatus;
        this.newStatus = newStatus;
        this.reason = reason;
    }

    public IncidentStatus getPreviousStatus() {
        return previousStatus;
    }

    public IncidentStatus getNewStatus() {
        return newStatus;
    }

    public String getReason() {
        return reason;
    }
}
