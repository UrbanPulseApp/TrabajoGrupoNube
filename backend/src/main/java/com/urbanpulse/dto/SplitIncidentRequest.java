package com.urbanpulse.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Reports to move out of the incident of the URL (ADR-27): to {@code targetIncidentId} or, without it,
 * to a new incident with that {@code title}, since the reports have none.
 */
@TitleRequiredForNewIncident
public class SplitIncidentRequest implements NewIncidentTitle {

    @NotEmpty(message = "Elige al menos un aviso que separar")
    private List<@NotNull(message = "El identificador del aviso es obligatorio") UUID> reportIds;

    private UUID targetIncidentId;

    @Size(max = 120, message = "El título no puede superar los 120 caracteres")
    private String title;

    @NotBlank(message = "El motivo es obligatorio")
    @Size(max = 1000, message = "El motivo no puede superar los 1000 caracteres")
    private String reason;

    public SplitIncidentRequest() {
    }

    public List<UUID> getReportIds() {
        return reportIds;
    }

    public void setReportIds(List<UUID> reportIds) {
        this.reportIds = reportIds;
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

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
