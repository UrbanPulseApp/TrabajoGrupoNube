package com.urbanpulse.dto;

import com.urbanpulse.enums.IncidentStatus;

import java.time.LocalDateTime;
import java.util.UUID;

/** Minimum data to paint an incident on the map (ADR-24). The description is read from its detail. */
public class MapIncidentResponse {

    private UUID id;
    private String title;
    private String category;
    private IncidentStatus status;
    private LocalDateTime createdAt;
    private Double latitude;
    private Double longitude;
    private int reportCount;

    public MapIncidentResponse(UUID id, String title, String category,
                               IncidentStatus status, LocalDateTime createdAt,
                               Double latitude, Double longitude, int reportCount) {
        this.id = id;
        this.title = title;
        this.category = category;
        this.status = status;
        this.createdAt = createdAt;
        this.latitude = latitude;
        this.longitude = longitude;
        this.reportCount = reportCount;
    }

    public UUID getId() { return id; }
    public String getTitle() { return title; }
    public String getCategory() { return category; }
    public IncidentStatus getStatus() { return status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public int getReportCount() { return reportCount; }
}
