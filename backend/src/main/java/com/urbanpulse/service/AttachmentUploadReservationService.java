package com.urbanpulse.service;

import com.urbanpulse.entity.AttachmentUploadReservation;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.AttachmentUploadReservationRepository;
import com.urbanpulse.repository.IncidentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class AttachmentUploadReservationService {
    public static final long MAX_ATTACHMENTS = 4L;
    private static final long RESERVATION_MINUTES = 30L;
    private static final long RETRY_MINUTES = 5L;

    private final AttachmentRepository attachmentRepository;
    private final AttachmentUploadReservationRepository reservationRepository;
    private final IncidentRepository incidentRepository;

    public AttachmentUploadReservationService(AttachmentRepository attachmentRepository,
                                              AttachmentUploadReservationRepository reservationRepository,
                                              IncidentRepository incidentRepository) {
        this.attachmentRepository = attachmentRepository;
        this.reservationRepository = reservationRepository;
        this.incidentRepository = incidentRepository;
    }

    @Transactional
    public void reserve(UUID incidentId, String publicId) {
        Incident incident = lockIncident(incidentId);
        LocalDateTime now = LocalDateTime.now();
        long used = attachmentRepository.countByIncidentId(incidentId)
                + reservationRepository.countByIncidentIdAndExpiresAtAfter(incidentId, now);
        if (used >= MAX_ATTACHMENTS) {
            throw new IllegalArgumentException("Una incidencia admite como máximo 4 evidencias, incluidas las cargas pendientes.");
        }

        AttachmentUploadReservation reservation = new AttachmentUploadReservation();
        reservation.setPublicId(publicId);
        reservation.setIncident(incident);
        reservation.setExpiresAt(now.plusMinutes(RESERVATION_MINUTES));
        reservationRepository.saveAndFlush(reservation);
    }

    @Transactional
    public void recordCleanupFailure(String publicId, Exception failure) {
        reservationRepository.findById(publicId).ifPresent(reservation -> {
            reservation.setCleanupAttempts(reservation.getCleanupAttempts() + 1);
            reservation.setLastCleanupError(truncate(failure.getMessage(), 1000));
            reservation.setExpiresAt(LocalDateTime.now().plusMinutes(RETRY_MINUTES));
            reservationRepository.save(reservation);
        });
    }

    @Transactional
    public void removeAfterSuccessfulCleanup(String publicId) {
        reservationRepository.deleteById(publicId);
    }

    private Incident lockIncident(UUID incidentId) {
        return incidentRepository.findByIdForUpdate(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("Incidencia no encontrada: " + incidentId));
    }

    private String truncate(String value, int maxLength) {
        if (value == null) return "Error de borrado sin detalle";
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
