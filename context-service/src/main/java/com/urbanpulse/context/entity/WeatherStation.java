package com.urbanpulse.context.entity;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.Id;
import javax.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** AEMET weather station (ADR-29, ADR-30). */
@Entity
@Table(name = "weather_stations")
public class WeatherStation {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "aemet_code", nullable = false, length = 20)
    private String aemetCode;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WeatherStation() {
        // Required by JPA
    }

    public WeatherStation(String aemetCode, String name, double latitude, double longitude, Instant updatedAt) {
        this.aemetCode = aemetCode;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getAemetCode() {
        return aemetCode;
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

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
