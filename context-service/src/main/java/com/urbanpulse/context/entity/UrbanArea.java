package com.urbanpulse.context.entity;

import com.urbanpulse.context.enums.UrbanAreaType;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.Id;
import javax.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Neighbourhood or district with its boundary in WGS84 (ADR-28, ADR-30). */
@Entity
@Table(name = "urban_areas")
public class UrbanArea {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "source", nullable = false, length = 50)
    private String source;

    @Column(name = "external_id", nullable = false, length = 100)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private UrbanAreaType type;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    /** GeoJSON geometry (Polygon or MultiPolygon), longitude first. */
    @Column(name = "boundary", nullable = false, columnDefinition = "text")
    private String boundary;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    protected UrbanArea() {
        // Required by JPA
    }

    public UrbanArea(String source, String externalId, UrbanAreaType type, String name,
                     String boundary, Instant ingestedAt) {
        this.source = source;
        this.externalId = externalId;
        this.type = type;
        this.name = name;
        this.boundary = boundary;
        this.ingestedAt = ingestedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getSource() {
        return source;
    }

    public String getExternalId() {
        return externalId;
    }

    public UrbanAreaType getType() {
        return type;
    }

    public String getName() {
        return name;
    }

    public String getBoundary() {
        return boundary;
    }

    public Instant getIngestedAt() {
        return ingestedAt;
    }
}
