package com.urbanpulse.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.urbanpulse.enums.IncidentStatus;

import java.time.LocalDateTime;
import java.util.UUID;

public class IncidentResponse {

    private UUID id;
    private String title;
    private String description;
    private String category;
    private IncidentStatus status;
    private LocalDateTime createdAt;
    private LocationResponse location;
    private int reportCount;

    // Only in MERGED: the incident that absorbed this one (ADR-27).
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private UUID mergedIntoIncidentId;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Double distanceMeters;

    public IncidentResponse() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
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

    public IncidentStatus getStatus() {
        return status;
    }

    public void setStatus(IncidentStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocationResponse getLocation() {
        return location;
    }

    public void setLocation(LocationResponse location) {
        this.location = location;
    }

    public int getReportCount() {
        return reportCount;
    }

    public void setReportCount(int reportCount) {
        this.reportCount = reportCount;
    }

    public UUID getMergedIntoIncidentId() {
        return mergedIntoIncidentId;
    }

    public void setMergedIntoIncidentId(UUID mergedIntoIncidentId) {
        this.mergedIntoIncidentId = mergedIntoIncidentId;
    }

    public Double getDistanceMeters() {
        return distanceMeters;
    }

    public void setDistanceMeters(Double distanceMeters) {
        this.distanceMeters = distanceMeters;
    }
}
