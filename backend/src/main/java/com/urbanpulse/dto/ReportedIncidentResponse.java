package com.urbanpulse.dto;

import com.urbanpulse.enums.IncidentStatus;

import java.time.LocalDateTime;
import java.util.UUID;

/** Incident of the "reported by more people" ranking of the panel. */
public class ReportedIncidentResponse {

    private UUID id;
    private String title;
    private String category;
    private IncidentStatus status;
    private LocalDateTime createdAt;
    private int reportCount;

    public ReportedIncidentResponse() {
    }

    public ReportedIncidentResponse(UUID id, String title, String category, IncidentStatus status,
                                    LocalDateTime createdAt, int reportCount) {
        this.id = id;
        this.title = title;
        this.category = category;
        this.status = status;
        this.createdAt = createdAt;
        this.reportCount = reportCount;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public IncidentStatus getStatus() { return status; }
    public void setStatus(IncidentStatus status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public int getReportCount() { return reportCount; }
    public void setReportCount(int reportCount) { this.reportCount = reportCount; }
}
