package com.urbanpulse.service;

import com.urbanpulse.dto.IncidentResponse;
import com.urbanpulse.dto.MergeIncidentsRequest;
import com.urbanpulse.dto.SplitIncidentRequest;
import com.urbanpulse.entity.Attachment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.Report;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.exception.IncidentStateConflictException;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Merges duplicated incidents and splits reports that were grouped by mistake (ADR-27). Each operation
 * changes several incidents in one transaction: all of it is applied or nothing is.
 */
@Service
public class IncidentGroupingService {

    private static final Logger log = LoggerFactory.getLogger(IncidentGroupingService.class);

    private final IncidentService incidentService;
    private final GroupingSuggestionService suggestionService;
    private final IncidentRepository incidentRepository;
    private final AttachmentRepository attachmentRepository;
    private final EntityManager entityManager;

    public IncidentGroupingService(IncidentService incidentService,
                                   GroupingSuggestionService suggestionService,
                                   IncidentRepository incidentRepository,
                                   AttachmentRepository attachmentRepository,
                                   EntityManager entityManager) {
        this.incidentService = incidentService;
        this.suggestionService = suggestionService;
        this.incidentRepository = incidentRepository;
        this.attachmentRepository = attachmentRepository;
        this.entityManager = entityManager;
    }

    /** The target takes the reports and files of the sources, which become MERGED. */
    @Transactional
    public IncidentResponse merge(UUID targetId, MergeIncidentsRequest request) {
        Set<UUID> sourceIds = new LinkedHashSet<>(request.getSourceIncidentIds());
        if (sourceIds.contains(targetId)) {
            throw new IllegalArgumentException("Una incidencia no se puede fusionar consigo misma");
        }
        Incident target = findIncident(targetId);
        List<Incident> sources = sourceIds.stream().map(this::findIncident).collect(Collectors.toList());

        requireActive(target);
        for (Incident source : sources) {
            if (!source.getStatus().canTransitionTo(IncidentStatus.MERGED)) {
                throw new IncidentStateConflictException("La incidencia \"" + source.getTitle() + "\""
                        + (source.getStatus() == IncidentStatus.MERGED ? " ya se ha fusionado con otra."
                        : " ya no se puede fusionar con otra: solo se puede antes de asignarla."));
            }
        }
        List<Incident> involved = new ArrayList<>(sources);
        involved.add(target);
        reserve(involved);

        for (Incident source : sources) {
            target.absorb(source);
            attachmentRepository.findByIncidentIdOrderByCreatedAtAsc(source.getId())
                    .forEach(attachment -> attachment.setIncident(target));
            incidentService.changeStatus(source, IncidentStatus.MERGED, request.getReason().trim());
        }
        incidentRepository.flush();
        log.info("Incidents {} merged into {}", sourceIds, targetId);
        return incidentService.mapToResponse(target);
    }

    /**
     * Moves some reports, with their files, to another incident or to a new one.
     *
     * @return the incident that receives the reports
     */
    @Transactional
    public IncidentResponse split(UUID sourceId, SplitIncidentRequest request) {
        if (sourceId.equals(request.getTargetIncidentId())) {
            throw new IllegalArgumentException("Elige una incidencia distinta de la que quieres separar");
        }
        Incident source = findIncident(sourceId);
        Incident target = request.getTargetIncidentId() == null ? null : findIncident(request.getTargetIncidentId());

        if (source.getStatus().isFinal()) {
            throw new IncidentStateConflictException("Una incidencia finalizada no se puede separar.");
        }
        List<Incident> involved = new ArrayList<>();
        involved.add(source);
        if (target != null) {
            requireActive(target);
            involved.add(target);
        }
        reserve(involved);

        // Read after reserving the incident, so nobody else can be moving them.
        List<Report> chosen = findChosenReports(source, new HashSet<>(request.getReportIds()));
        Incident destination = target != null ? target : newIncidentFrom(chosen.get(0), request.getTitle());
        source.moveReportsTo(destination, chosen);
        if (target == null) {
            incidentService.register(destination, request.getReason().trim());
        }
        moveAttachments(source, destination, chosen);
        // They are next to each other, but the operator has just said that they are different problems.
        suggestionService.dismiss(sourceId, destination.getId());
        incidentRepository.flush();
        log.info("{} reports of incident {} moved to {}", chosen.size(), sourceId, destination.getId());
        return incidentService.mapToResponse(destination);
    }

    // Oldest first: a new incident copies the data of the first one.
    private List<Report> findChosenReports(Incident source, Set<UUID> reportIds) {
        List<Report> chosen = source.getReports().stream()
                .filter(report -> reportIds.contains(report.getId()))
                .sorted(Comparator.comparing(Report::getCreatedAt))
                .collect(Collectors.toList());
        if (chosen.size() < reportIds.size()) {
            throw new IncidentStateConflictException(
                    "Alguno de los avisos elegidos ya no está en esta incidencia. Vuelve a cargarla.");
        }
        if (chosen.size() == source.getReports().size()) {
            throw new IncidentStateConflictException("La incidencia tiene que conservar al menos un aviso.");
        }
        return chosen;
    }

    private Incident newIncidentFrom(Report report, String title) {
        Incident incident = new Incident();
        incident.setTitle(title.trim());
        incident.setDescription(report.getDescription());
        incident.setCategory(report.getCategory());
        incident.setLatitude(report.getLatitude());
        incident.setLongitude(report.getLongitude());
        incident.setStatus(IncidentStatus.REPORTED);
        // The problem is known since the report, not since the operator separated it.
        incident.setCreatedAt(report.getCreatedAt());
        return incident;
    }

    private void moveAttachments(Incident source, Incident destination, Collection<Report> reports) {
        Set<UUID> reportIds = reports.stream().map(Report::getId).collect(Collectors.toSet());
        for (Attachment attachment : attachmentRepository.findByIncidentIdOrderByCreatedAtAsc(source.getId())) {
            if (reportIds.contains(attachment.getReportId())) {
                attachment.setIncident(destination);
            }
        }
    }

    /**
     * Increments the version of the incidents right away, which fails if any of them changed since it
     * was read. Whoever comes second gets a 409. It also covers the changes that do not touch the
     * incident row itself, such as moving one of two reports of the same person. The fixed order
     * prevents two operations from blocking each other.
     */
    private void reserve(List<Incident> incidents) {
        incidents.stream()
                .sorted(Comparator.comparing(Incident::getId))
                .forEach(incident -> entityManager.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT));
    }

    private void requireActive(Incident incident) {
        if (!incident.getStatus().isActive()) {
            throw new IncidentStateConflictException("La incidencia \"" + incident.getTitle()
                    + "\" ya no está abierta y no puede recibir avisos de otra.");
        }
    }

    private Incident findIncident(UUID id) {
        return incidentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Incidencia no encontrada: " + id));
    }
}
