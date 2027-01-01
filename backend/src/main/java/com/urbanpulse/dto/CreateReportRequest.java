package com.urbanpulse.dto;

import javax.validation.constraints.DecimalMax;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.util.UUID;

/**
 * What a citizen reports (ADR-25). With {@code targetIncidentId} the report joins that incident,
 * confirmed by the citizen as the same problem; without it, it creates a new one.
 */
@TitleRequiredForNewIncident
public class CreateReportRequest implements NewIncidentTitle {

    // Incident that the citizen recognised as the same problem (ADR-26).
    private UUID targetIncidentId;

    @Size(max = 120, message = "El título no puede superar los 120 caracteres")
    private String title;

    @NotBlank(message = "La descripción es obligatoria")
    @Size(max = 1000, message = "La descripción no puede superar los 1000 caracteres")
    private String description;

    @Size(max = 80, message = "La categoría no puede superar los 80 caracteres")
    private String category;

    @NotNull(message = "La latitud es obligatoria")
    @DecimalMin(value = "-90.0", message = "La latitud debe ser mayor o igual que -90")
    @DecimalMax(value = "90.0", message = "La latitud debe ser menor o igual que 90")
    private Double latitude;

    @NotNull(message = "La longitud es obligatoria")
    @DecimalMin(value = "-180.0", message = "La longitud debe ser mayor o igual que -180")
    @DecimalMax(value = "180.0", message = "La longitud debe ser menor o igual que 180")
    private Double longitude;

    public CreateReportRequest() {
    }

    @Override
    public UUID getTargetIncidentId() {
        return targetIncidentId;
    }

    public void setTargetIncidentId(UUID targetIncidentId) {
        this.targetIncidentId = targetIncidentId;
    }

    @Override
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
}
