package com.urbanpulse.entity;

import com.urbanpulse.cache.DashboardCacheInvalidator;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.ReportLinkType;
import org.hibernate.annotations.DynamicUpdate;

import javax.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

// Only the changed columns are updated: a status change must not overwrite the report counter that
// another transaction has just incremented, nor the other way round.
@Entity
@EntityListeners(DashboardCacheInvalidator.class)
@DynamicUpdate
@Table(name = "incidents")
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column
    private String category;

    @Column(nullable = false)
    private Double latitude;

    @Column(nullable = false)
    private Double longitude;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentStatus status;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    // Citizen reports of this incident (ADR-25). They are only added through this class, which keeps
    // the counter and the date of the last report consistent in the same transaction.
    @OneToMany(mappedBy = "incident", cascade = CascadeType.PERSIST)
    private List<Report> reports = new ArrayList<>();

    @Column(nullable = false)
    private int reportCount;

    @Column(nullable = false)
    private LocalDateTime lastReportedAt;

    public Incident() {
    }

    /**
     * Adds the report that originates this incident, with its same text, category, location and date.
     *
     * @param reporterId user who reports, or null when it is unknown
     */
    public Report addOriginalReport(UUID reporterId) {
        if (reportCount > 0) {
            throw new IllegalStateException("The incident already has its original report");
        }
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        Report report = new Report(this, reporterId, description, category, latitude, longitude,
                ReportLinkType.ORIGINAL, createdAt);
        reports.add(report);
        reportCount = 1;
        lastReportedAt = createdAt;
        return report;
    }

    /**
     * Adds a report that a citizen confirmed as this same problem (ADR-26). The incident keeps its own
     * text, category and location. A person who reports again is not counted twice.
     *
     * @param reporterId user who reports, or null when it is unknown (counted as a different person)
     */
    public Report addConfirmedReport(UUID reporterId, String description, String category,
                                     Double latitude, Double longitude, LocalDateTime reportedAt) {
        boolean alreadyCounted = reporterId != null
                && reports.stream().anyMatch(report -> reporterId.equals(report.getReporterId()));
        Report report = new Report(this, reporterId, description, category, latitude, longitude,
                ReportLinkType.CITIZEN_CONFIRMED, reportedAt);
        reports.add(report);
        if (!alreadyCounted) {
            reportCount++;
        }
        lastReportedAt = reportedAt;
        return report;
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

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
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

    public List<Report> getReports() {
        return Collections.unmodifiableList(reports);
    }

    public int getReportCount() {
        return reportCount;
    }

    public LocalDateTime getLastReportedAt() {
        return lastReportedAt;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.lastReportedAt == null) {
            this.lastReportedAt = this.createdAt;
        }
    }
}