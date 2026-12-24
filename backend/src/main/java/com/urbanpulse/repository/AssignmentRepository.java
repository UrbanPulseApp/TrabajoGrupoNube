package com.urbanpulse.repository;

import com.urbanpulse.entity.Assignment;
import com.urbanpulse.enums.AssignmentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssignmentRepository extends JpaRepository<Assignment, UUID> {

    Page<Assignment> findByIncidentId(UUID incidentId, Pageable pageable);

    Optional<Assignment> findByIdAndIncidentId(UUID id, UUID incidentId);

    boolean existsByIncidentIdAndStatus(UUID incidentId, AssignmentStatus status);

    List<Assignment> findByIncidentIdAndStatus(UUID incidentId, AssignmentStatus status);
}
