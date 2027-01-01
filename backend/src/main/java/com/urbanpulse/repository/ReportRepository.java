package com.urbanpulse.repository;

import com.urbanpulse.entity.Report;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Read access to the reports; they are created only through {@link com.urbanpulse.entity.Incident}. */
public interface ReportRepository extends JpaRepository<Report, UUID> {

    Page<Report> findByIncident_Id(UUID incidentId, Pageable pageable);

    Optional<Report> findByIdAndIncident_Id(UUID id, UUID incidentId);
}
