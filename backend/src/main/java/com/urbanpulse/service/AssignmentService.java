package com.urbanpulse.service;

import com.urbanpulse.dto.AssignmentResponse;
import com.urbanpulse.dto.CreateAssignmentRequest;
import com.urbanpulse.dto.UpdateAssignmentStatusRequest;
import com.urbanpulse.entity.Assignment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.StatusChange;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.exception.InvalidTransitionException;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.outbox.AuditEventPublisher;
import com.urbanpulse.outbox.AuditEventTypes;
import com.urbanpulse.outbox.IncidentStatusChangedPayload;
import com.urbanpulse.repository.AssignmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.pagination.PageParameters;
import com.urbanpulse.repository.StatusChangeRepository;
import com.urbanpulse.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AssignmentService {

    private final AssignmentRepository assignmentRepository;
    private final IncidentRepository incidentRepository;
    private final StatusChangeRepository statusChangeRepository;
    private final UserRepository userRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditEventPublisher auditEventPublisher;

    public AssignmentService(AssignmentRepository assignmentRepository,
                             IncidentRepository incidentRepository,
                             StatusChangeRepository statusChangeRepository,
                             UserRepository userRepository,
                             CurrentUserProvider currentUserProvider,
                             AuditEventPublisher auditEventPublisher) {
        this.assignmentRepository = assignmentRepository;
        this.incidentRepository = incidentRepository;
        this.statusChangeRepository = statusChangeRepository;
        this.userRepository = userRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditEventPublisher = auditEventPublisher;
    }

    @Transactional
    public AssignmentResponse create(UUID incidentId, CreateAssignmentRequest request) {

        // La incidencia debe existir antes de asignarla (404 si no existe).
        // Row lock: a report that arrives meanwhile waits instead of making the operator retry.
        Incident incident = incidentRepository.findByIdForUpdate(incidentId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Incidencia no encontrada: " + incidentId)
                );

        // RF11: solo una incidencia validada o reabierta puede asignarse.
        // RF12: la transición a ASSIGNED debe ser una transición permitida.
        if (!incident.getStatus().canTransitionTo(IncidentStatus.ASSIGNED)) {
            throw new InvalidTransitionException(
                    "No se puede asignar una incidencia en estado " + incident.getStatus());
        }
        if (assignmentRepository.existsByIncidentIdAndStatus(incidentId, AssignmentStatus.ACTIVE)) {
            throw new InvalidTransitionException("La incidencia ya tiene una asignación activa");
        }
        // Same answer for the three cases, so the error does not reveal which user ids exist.
        if (request.getTechnicianId() != null && !userRepository.existsByIdAndRoleAndActiveTrue(
                request.getTechnicianId(), Role.TECHNICIAN)) {
            throw new IllegalArgumentException("El técnico indicado no existe o no está disponible");
        }

        Assignment assignment = new Assignment();

        assignment.setIncidentId(incidentId);
        assignment.setDepartment(request.getDepartment());
        assignment.setTeamId(request.getTeamId());
        assignment.setTechnicianId(request.getTechnicianId());
        assignment.setNotes(request.getNotes());

        // Toda asignación nueva comienza activa.
        assignment.setStatus(AssignmentStatus.ACTIVE);
        assignment.setAssignedAt(LocalDateTime.now());

        Assignment savedAssignment = assignmentRepository.save(assignment);

        // La incidencia pasa a ASSIGNED y queda auditado el cambio (RF12).
        registerStatusChange(incident, IncidentStatus.ASSIGNED,
                "Asignada a " + request.getDepartment());

        return mapToResponse(savedAssignment);
    }

    // Most recent first (ADR-20): each reassignment adds a row, so the list has no natural limit.
    @Transactional(readOnly = true)
    public Page<AssignmentResponse> getByIncident(UUID incidentId, int page, int size) {
        if (!incidentRepository.existsById(incidentId)) {
            throw new ResourceNotFoundException("Incidencia no encontrada: " + incidentId);
        }
        Page<Assignment> assignments = assignmentRepository.findByIncidentId(incidentId,
                PageParameters.of(page, size, Sort.by(Sort.Direction.DESC, "assignedAt")));
        Map<UUID, String> technicianNames = findTechnicianNames(assignments.stream()
                .map(Assignment::getTechnicianId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return assignments.map(assignment -> mapToResponse(assignment, technicianNames));
    }

    @Transactional
    public AssignmentResponse updateStatus(UUID incidentId, UUID assignmentId,
                                           UpdateAssignmentStatusRequest request) {
        Assignment assignment = assignmentRepository.findByIdAndIncidentId(assignmentId, incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("Asignación no encontrada: " + assignmentId));
        if (assignment.getStatus() != AssignmentStatus.ACTIVE) {
            throw new InvalidTransitionException("Solo se puede cerrar una asignación activa");
        }
        if (request.getStatus() == AssignmentStatus.ACTIVE) {
            throw new InvalidTransitionException("Una asignación cerrada no puede volver a estar activa");
        }

        assignment.setStatus(request.getStatus());
        assignment.setCompletedAt(LocalDateTime.now());
        if (request.getNotes() != null && !request.getNotes().trim().isEmpty()) {
            String currentNotes = assignment.getNotes();
            assignment.setNotes(currentNotes == null || currentNotes.trim().isEmpty()
                    ? request.getNotes().trim()
                    : currentNotes + "\n" + request.getNotes().trim());
        }
        return mapToResponse(assignmentRepository.save(assignment));
    }

    /**
     * Cancels the active assignment of an incident that goes back to VALIDATED (RF12), so it can be
     * assigned again. Runs in the caller's transaction.
     */
    @Transactional
    public void cancelActive(UUID incidentId) {
        for (Assignment assignment : assignmentRepository.findByIncidentIdAndStatus(
                incidentId, AssignmentStatus.ACTIVE)) {
            assignment.setStatus(AssignmentStatus.CANCELLED);
            assignment.setCompletedAt(LocalDateTime.now());
            assignmentRepository.save(assignment);
        }
    }

    private void registerStatusChange(Incident incident, IncidentStatus newStatus, String reason) {

        IncidentStatus previous = incident.getStatus();

        incident.setStatus(newStatus);
        incidentRepository.save(incident);

        StatusChange change = new StatusChange();
        change.setIncidentId(incident.getId());
        change.setPreviousStatus(previous);
        change.setNewStatus(newStatus);
        change.setReason(reason);
        change.setChangedAt(LocalDateTime.now());
        change.setActorId(currentUserProvider.getCurrentUserId().orElse(null));

        statusChangeRepository.save(change);
        auditEventPublisher.record(AuditEventTypes.INCIDENT_STATUS_CHANGED, incident.getId(),
                new IncidentStatusChangedPayload(previous, newStatus, reason));
    }

    // One query per page instead of one per assignment.
    private Map<UUID, String> findTechnicianNames(Set<UUID> technicianIds) {
        if (technicianIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return userRepository.findAllById(technicianIds).stream()
                .collect(Collectors.toMap(User::getId, User::getName));
    }

    private AssignmentResponse mapToResponse(Assignment assignment) {
        UUID technicianId = assignment.getTechnicianId();
        return mapToResponse(assignment, findTechnicianNames(technicianId == null
                ? Collections.emptySet() : Collections.singleton(technicianId)));
    }

    private AssignmentResponse mapToResponse(Assignment assignment, Map<UUID, String> technicianNames) {

        AssignmentResponse response = new AssignmentResponse();

        response.setId(assignment.getId());
        response.setIncidentId(assignment.getIncidentId());
        response.setDepartment(assignment.getDepartment());
        response.setTeamId(assignment.getTeamId());
        response.setTechnicianId(assignment.getTechnicianId());
        response.setTechnicianName(assignment.getTechnicianId() == null
                ? null : technicianNames.get(assignment.getTechnicianId()));
        response.setStatus(assignment.getStatus());
        response.setNotes(assignment.getNotes());
        response.setAssignedAt(assignment.getAssignedAt());
        response.setCompletedAt(assignment.getCompletedAt());

        return response;
    }
}

