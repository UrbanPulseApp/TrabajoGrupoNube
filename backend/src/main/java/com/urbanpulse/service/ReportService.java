package com.urbanpulse.service;

import com.urbanpulse.dto.CreateIncidentRequest;
import com.urbanpulse.dto.CreateReportRequest;
import com.urbanpulse.dto.LocationResponse;
import com.urbanpulse.dto.ReportResponse;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.Report;
import com.urbanpulse.exception.ReportTargetNotEligibleException;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.repository.IncidentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Registers citizen reports (ADR-25 and ADR-26): a report either joins the incident that the citizen
 * confirmed as the same problem or creates a new one. Nothing is grouped without that confirmation.
 */
@Service
public class ReportService {

    private final IncidentService incidentService;
    private final IncidentRepository incidentRepository;
    private final ReportGroupingCriterion groupingCriterion;
    private final CurrentUserProvider currentUserProvider;

    public ReportService(IncidentService incidentService,
                         IncidentRepository incidentRepository,
                         ReportGroupingCriterion groupingCriterion,
                         CurrentUserProvider currentUserProvider) {
        this.incidentService = incidentService;
        this.incidentRepository = incidentRepository;
        this.groupingCriterion = groupingCriterion;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public ReportResponse create(CreateReportRequest request) {
        Report report = request.getTargetIncidentId() == null
                ? createIncident(request)
                : joinIncident(request);
        return mapToResponse(report);
    }

    private Report createIncident(CreateReportRequest request) {
        CreateIncidentRequest incidentRequest = new CreateIncidentRequest();
        incidentRequest.setTitle(request.getTitle());
        incidentRequest.setDescription(request.getDescription());
        incidentRequest.setCategory(request.getCategory());
        incidentRequest.setLatitude(request.getLatitude());
        incidentRequest.setLongitude(request.getLongitude());
        return incidentService.registerWithOriginalReport(incidentRequest).getReports().get(0);
    }

    private Report joinIncident(CreateReportRequest request) {
        UUID targetId = request.getTargetIncidentId();
        // Row lock: simultaneous reports of the same incident wait for each other, so none is lost
        // and the citizen never has to retry.
        Incident incident = incidentRepository.findByIdForUpdate(targetId)
                .orElseThrow(() -> new ResourceNotFoundException("Incidencia no encontrada: " + targetId));

        // The candidate may have been resolved or corrected since the form showed it.
        if (!groupingCriterion.isCandidate(incident, request.getCategory(),
                request.getLatitude(), request.getLongitude())) {
            throw new ReportTargetNotEligibleException(
                    "La incidencia elegida ya no admite tu aviso: debe seguir abierta, ser de la misma categoría "
                            + "y estar a un máximo de " + Math.round(groupingCriterion.getRadiusMeters()) + " m.");
        }

        Report report = incident.addConfirmedReport(currentUserProvider.getCurrentUserId().orElse(null),
                request.getDescription(), request.getCategory(),
                request.getLatitude(), request.getLongitude(), LocalDateTime.now());
        // The incident is already managed: flushing persists the new report and gives it its id. Calling
        // save() would merge the incident and replace the report with an empty copy.
        incidentRepository.flush();
        return report;
    }

    private ReportResponse mapToResponse(Report report) {
        ReportResponse response = new ReportResponse();
        response.setReportId(report.getId());
        response.setIncidentId(report.getIncident().getId());
        response.setLinkType(report.getLinkType());
        response.setDescription(report.getDescription());
        response.setCategory(report.getCategory());
        response.setLocation(new LocationResponse(report.getLatitude(), report.getLongitude()));
        response.setCreatedAt(report.getCreatedAt());
        return response;
    }
}
