package com.urbanpulse.context.entity;

import com.urbanpulse.context.enums.UrbanAssetType;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.Id;
import javax.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Georeferenced municipal asset: a bus stop or a traffic light (ADR-28, ADR-30).
 *
 * <p>The {@code metadata} column is not mapped yet: the ingestion (#125) decides which fields it keeps.
 */
@Entity
@Table(name = "urban_assets")
public class UrbanAsset {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "source", nullable = false, length = 50)
    private String source;

    @Column(name = "external_id", nullable = false, length = 100)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private UrbanAssetType type;

    @Column(name = "name", length = 200)
    private String name;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    protected UrbanAsset() {
        // Required by JPA
    }

    public UrbanAsset(String source, String externalId, UrbanAssetType type, String name, double latitude, double longitude,
                      Instant ingestedAt) {
        this.source = source;
        this.externalId = externalId;
        this.type = type;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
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

    public UrbanAssetType getType() {
        return type;
    }

    public String getName() {
        return name;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public Instant getIngestedAt() {
        return ingestedAt;
    }
}
