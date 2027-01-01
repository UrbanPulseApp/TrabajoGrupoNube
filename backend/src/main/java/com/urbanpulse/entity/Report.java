package com.urbanpulse.entity;

import com.urbanpulse.enums.ReportLinkType;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * What a citizen reported (ADR-25). Many reports can describe the same {@link Incident}, which is the
 * unit of work of the municipal staff and the only one with a life cycle.
 *
 * <p>Reports are created only through {@link Incident}, the root of the aggregate. The text, category,
 * location, author and date never change: that is why there are no setters.</p>
 */
@Entity
@Table(name = "reports")
public class Report {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    // User who reported, referenced by id because it belongs to another aggregate. Null for the
    // reports of the incidents that existed before this entity (D-F3-05). Personal data: never
    // expose it in public responses.
    @Column(updatable = false)
    private UUID reporterId;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String description;

    @Column(updatable = false)
    private String category;

    @Column(nullable = false, updatable = false)
    private Double latitude;

    @Column(nullable = false, updatable = false)
    private Double longitude;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportLinkType linkType;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Report() {
    }

    Report(Incident incident, UUID reporterId, String description, String category,
           Double latitude, Double longitude, ReportLinkType linkType, LocalDateTime createdAt) {
        this.incident = incident;
        this.reporterId = reporterId;
        this.description = description;
        this.category = category;
        this.latitude = latitude;
        this.longitude = longitude;
        this.linkType = linkType;
        this.createdAt = createdAt;
    }

    /** The report changes incident, never its content. Only {@link Incident} moves its reports. */
    void moveTo(Incident newIncident, ReportLinkType newLinkType) {
        this.incident = newIncident;
        this.linkType = newLinkType;
    }

    public UUID getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public UUID getReporterId() {
        return reporterId;
    }

    public String getDescription() {
        return description;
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

    public ReportLinkType getLinkType() {
        return linkType;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
