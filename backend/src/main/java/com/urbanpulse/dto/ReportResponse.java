package com.urbanpulse.dto;

import com.urbanpulse.enums.ReportLinkType;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Registered report and the incident it belongs to. It never includes who reported it (ADR-25).
 */
public class ReportResponse {

    private UUID reportId;
    private UUID incidentId;
    private ReportLinkType linkType;
    private String description;
    private String category;
    private LocationResponse location;
    private LocalDateTime createdAt;

    public ReportResponse() {
    }

    public UUID getReportId() {
        return reportId;
    }

    public void setReportId(UUID reportId) {
        this.reportId = reportId;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public void setIncidentId(UUID incidentId) {
        this.incidentId = incidentId;
    }

    public ReportLinkType getLinkType() {
        return linkType;
    }

    public void setLinkType(ReportLinkType linkType) {
        this.linkType = linkType;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public LocationResponse getLocation() {
        return location;
    }

    public void setLocation(LocationResponse location) {
        this.location = location;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
