package com.urbanpulse.context.entity;

import com.urbanpulse.context.enums.UrbanAssetType;
import org.hibernate.annotations.ColumnTransformer;

import javax.persistence.Column;
import javax.persistence.Convert;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.Id;
import javax.persistence.Table;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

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

    @Convert(converter = MetadataConverter.class)
    @ColumnTransformer(write = "cast(? as jsonb)")
    @Column(name = "metadata", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> metadata;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    protected UrbanAsset() {
    }

    public UrbanAsset(String source, String externalId, UrbanAssetType type, String name, double latitude, double longitude,
                      Instant ingestedAt) {
        this(source, externalId, type, name, latitude, longitude, Map.of(), ingestedAt);
    }

    public UrbanAsset(String source, String externalId, UrbanAssetType type, String name, double latitude, double longitude,
                      Map<String, String> metadata, Instant ingestedAt) {
        this.source = source;
        this.externalId = externalId;
        this.type = type;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
        this.metadata = new TreeMap<>(metadata);
        this.ingestedAt = ingestedAt;
    }

    public boolean updateFrom(UrbanAsset incoming) {
        if (Objects.equals(name, incoming.name)
                && latitude == incoming.latitude
                && longitude == incoming.longitude
                && metadata.equals(incoming.metadata)) {
            return false;
        }
        name = incoming.name;
        latitude = incoming.latitude;
        longitude = incoming.longitude;
        metadata = new TreeMap<>(incoming.metadata);
        ingestedAt = incoming.ingestedAt;
        return true;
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

    public Map<String, String> getMetadata() {
        return metadata;
    }

    public Instant getIngestedAt() {
        return ingestedAt;
    }
}
