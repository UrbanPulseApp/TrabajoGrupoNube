package com.urbanpulse.repository;

import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.IncidentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import javax.persistence.LockModeType;
import java.util.Optional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.query.Param;

public interface IncidentRepository extends JpaRepository<Incident, UUID>, JpaSpecificationExecutor<Incident>,
        IncidentMapQueries {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Incident i WHERE i.id = :id")
    Optional<Incident> findByIdForUpdate(@Param("id") UUID id);

    // The totals leave out the MERGED incidents: their reports already count in the one that absorbed them (ADR-27).
    long countByStatusNot(IncidentStatus status);

    long countByCreatedAtAfterAndStatusNot(LocalDateTime dateTime, IncidentStatus status);

    @Query("SELECT i.status, COUNT(i) FROM Incident i WHERE i.status <> com.urbanpulse.enums.IncidentStatus.MERGED GROUP BY i.status")
    List<Object[]> countGroupByStatus();

    @Query("SELECT i.category, COUNT(i) FROM Incident i WHERE i.category IS NOT NULL " +
            "AND i.status <> com.urbanpulse.enums.IncidentStatus.MERGED GROUP BY i.category")
    List<Object[]> countGroupByCategory();
}
