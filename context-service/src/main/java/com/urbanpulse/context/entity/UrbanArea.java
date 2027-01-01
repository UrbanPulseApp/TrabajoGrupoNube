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

    @Column(name = "boundary", nullable = false, columnDefinition = "text")
    private String boundary;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    protected UrbanArea() {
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

    public boolean updateFrom(UrbanArea incoming) {
        if (name.equals(incoming.name) && boundary.equals(incoming.boundary)) {
            return false;
        }
        name = incoming.name;
        boundary = incoming.boundary;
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
