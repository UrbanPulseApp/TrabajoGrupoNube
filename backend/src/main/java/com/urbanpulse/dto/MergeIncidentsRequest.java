package com.urbanpulse.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Duplicates that the incident of the URL absorbs (ADR-27). */
public class MergeIncidentsRequest {

    @NotEmpty(message = "Indica al menos una incidencia que fusionar")
    @Size(max = 20, message = "No se pueden fusionar más de 20 incidencias a la vez")
    private List<@NotNull(message = "El identificador de la incidencia es obligatorio") UUID> sourceIncidentIds;

    @NotBlank(message = "El motivo es obligatorio")
    @Size(max = 1000, message = "El motivo no puede superar los 1000 caracteres")
    private String reason;

    public MergeIncidentsRequest() {
    }

    public List<UUID> getSourceIncidentIds() {
        return sourceIncidentIds;
    }

    public void setSourceIncidentIds(List<UUID> sourceIncidentIds) {
        this.sourceIncidentIds = sourceIncidentIds;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
