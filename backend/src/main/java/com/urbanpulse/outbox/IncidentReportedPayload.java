package com.urbanpulse.outbox;

import com.urbanpulse.enums.IncidentStatus;

/** Data of {@link AuditEventTypes#INCIDENT_REPORTED} (ADR-34). */
public final class IncidentReportedPayload {

    private final String category;
    private final Double latitude;
    private final Double longitude;
    private final IncidentStatus status;

    public IncidentReportedPayload(String category, Double latitude, Double longitude, IncidentStatus status) {
        this.category = category;
        this.latitude = latitude;
        this.longitude = longitude;
        this.status = status;
    }

    public String getCategory() {
        return category;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public IncidentStatus getStatus() {
        return status;
    }
}
