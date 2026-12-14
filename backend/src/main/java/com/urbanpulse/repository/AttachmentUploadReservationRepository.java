package com.urbanpulse.repository;

import com.urbanpulse.entity.AttachmentUploadReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface AttachmentUploadReservationRepository extends JpaRepository<AttachmentUploadReservation, String> {
    long countByIncidentIdAndExpiresAtAfter(java.util.UUID incidentId, LocalDateTime now);

    Optional<AttachmentUploadReservation> findByPublicIdAndIncidentIdAndExpiresAtAfter(
            String publicId, java.util.UUID incidentId, LocalDateTime now);

    List<AttachmentUploadReservation> findTop50ByExpiresAtLessThanEqualOrderByExpiresAtAsc(LocalDateTime now);
}
