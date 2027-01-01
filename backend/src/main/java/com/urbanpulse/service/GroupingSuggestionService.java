package com.urbanpulse.service;

import com.urbanpulse.dto.GroupingSuggestionResponse;
import com.urbanpulse.entity.GroupingDismissal;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.repository.GroupingDismissalRepository;
import com.urbanpulse.repository.IncidentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Incidents that may be duplicates of another one, for an operator to merge or dismiss (ADR-26). They
 * are calculated on each request; only the dismissals are stored.
 */
@Service
public class GroupingSuggestionService {

    private static final int MAX_SUGGESTIONS = 10;

    private final IncidentService incidentService;
    private final IncidentRepository incidentRepository;
    private final GroupingDismissalRepository dismissalRepository;
    private final ReportGroupingCriterion groupingCriterion;
    private final CurrentUserProvider currentUserProvider;

    public GroupingSuggestionService(IncidentService incidentService,
                                     IncidentRepository incidentRepository,
                                     GroupingDismissalRepository dismissalRepository,
                                     ReportGroupingCriterion groupingCriterion,
                                     CurrentUserProvider currentUserProvider) {
        this.incidentService = incidentService;
        this.incidentRepository = incidentRepository;
        this.dismissalRepository = dismissalRepository;
        this.groupingCriterion = groupingCriterion;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional(readOnly = true)
    public List<GroupingSuggestionResponse> findSuggestions(UUID incidentId) {
        Incident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("Incidencia no encontrada: " + incidentId));
        if (!incident.getStatus().isActive()) {
            return Collections.emptyList();
        }
        Set<UUID> excluded = findDismissed(incidentId);
        excluded.add(incidentId);
        double latitude = incident.getLatitude();
        double longitude = incident.getLongitude();
        return incidentService.findActiveAround(latitude, longitude, groupingCriterion.getRadiusMeters()).stream()
                .filter(candidate -> !excluded.contains(candidate.getId()))
                .filter(candidate -> groupingCriterion.isCandidate(
                        candidate, incident.getCategory(), latitude, longitude))
                .map(candidate -> mapToResponse(candidate, IncidentService.calculateDistanceMeters(
                        latitude, longitude, candidate.getLatitude(), candidate.getLongitude())))
                .sorted(Comparator.comparingDouble(GroupingSuggestionResponse::getDistanceMeters))
                .limit(MAX_SUGGESTIONS)
                .collect(Collectors.toList());
    }

    @Transactional
    public void dismiss(UUID incidentId, UUID candidateId) {
        if (incidentId.equals(candidateId)) {
            throw new IllegalArgumentException("Una incidencia no puede ser sugerencia de sí misma");
        }
        for (UUID id : new UUID[]{incidentId, candidateId}) {
            if (!incidentRepository.existsById(id)) {
                throw new ResourceNotFoundException("Incidencia no encontrada: " + id);
            }
        }
        if (!dismissalRepository.existsByIncidentIdAndCandidateIncidentId(incidentId, candidateId)) {
            dismissalRepository.save(new GroupingDismissal(incidentId, candidateId,
                    currentUserProvider.getCurrentUserId().orElse(null), LocalDateTime.now()));
        }
    }

    private Set<UUID> findDismissed(UUID incidentId) {
        Set<UUID> dismissed = new HashSet<>();
        for (GroupingDismissal dismissal : dismissalRepository
                .findByIncidentIdOrCandidateIncidentId(incidentId, incidentId)) {
            dismissed.add(dismissal.getIncidentId());
            dismissed.add(dismissal.getCandidateIncidentId());
        }
        return dismissed;
    }

    private GroupingSuggestionResponse mapToResponse(Incident candidate, double distanceMeters) {
        GroupingSuggestionResponse response = new GroupingSuggestionResponse();
        response.setIncidentId(candidate.getId());
        response.setTitle(candidate.getTitle());
        response.setDescription(candidate.getDescription());
        response.setCategory(candidate.getCategory());
        response.setStatus(candidate.getStatus());
        response.setCreatedAt(candidate.getCreatedAt());
        response.setReportCount(candidate.getReportCount());
        response.setDistanceMeters(Math.round(distanceMeters * 10.0) / 10.0);
        return response;
    }
}
