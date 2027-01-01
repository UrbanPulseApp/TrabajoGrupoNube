package com.urbanpulse.repository;

import com.urbanpulse.entity.GroupingDismissal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GroupingDismissalRepository extends JpaRepository<GroupingDismissal, UUID> {

    boolean existsByIncidentIdAndCandidateIncidentId(UUID incidentId, UUID candidateIncidentId);

    // "These two are different" holds from both sides: pass the same id twice.
    List<GroupingDismissal> findByIncidentIdOrCandidateIncidentId(UUID incidentId, UUID candidateIncidentId);
}
