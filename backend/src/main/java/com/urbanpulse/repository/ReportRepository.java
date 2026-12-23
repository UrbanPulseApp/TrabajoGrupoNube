package com.urbanpulse.repository;

import com.urbanpulse.entity.Report;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Read access to the reports; they are created only through {@link com.urbanpulse.entity.Incident}. */
public interface ReportRepository extends JpaRepository<Report, UUID> {

    Optional<Report> findByIdAndIncident_Id(UUID id, UUID incidentId);
}
