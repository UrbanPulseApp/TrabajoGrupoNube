package com.urbanpulse.context.entity;

import com.urbanpulse.context.enums.ObservationMetric;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One measurement of a weather station at a given instant (ADR-29, ADR-30). */
@Entity
@Table(name = "external_observations")
public class ExternalObservation {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "station_id", nullable = false)
    private WeatherStation station;

    @Enumerated(EnumType.STRING)
    @Column(name = "metric", nullable = false, length = 30)
    private ObservationMetric metric;

    @Column(name = "value", nullable = false)
    private double value;

    @Column(name = "unit", nullable = false, length = 20)
    private String unit;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    @Column(name = "quality", length = 50)
    private String quality;

    protected ExternalObservation() {
        // Required by JPA
    }

    public ExternalObservation(WeatherStation station, ObservationMetric metric, double value, String unit,
                               Instant observedAt, Instant ingestedAt, String quality) {
        this.station = station;
        this.metric = metric;
        this.value = value;
        this.unit = unit;
        this.observedAt = observedAt;
        this.ingestedAt = ingestedAt;
        this.quality = quality;
    }

    public UUID getId() {
        return id;
    }

    public WeatherStation getStation() {
        return station;
    }

    public ObservationMetric getMetric() {
        return metric;
    }

    public double getValue() {
        return value;
    }

    public String getUnit() {
        return unit;
    }

    public Instant getObservedAt() {
        return observedAt;
    }

    public Instant getIngestedAt() {
        return ingestedAt;
    }

    public String getQuality() {
        return quality;
    }
}
