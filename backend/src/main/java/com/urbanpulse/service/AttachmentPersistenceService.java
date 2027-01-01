package com.urbanpulse.service;

import com.urbanpulse.dto.AttachmentResponse;
import com.urbanpulse.entity.Attachment;
import com.urbanpulse.entity.AttachmentUploadReservation;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.exception.IncidentStateConflictException;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.AttachmentUploadReservationRepository;
import com.urbanpulse.repository.IncidentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class AttachmentPersistenceService {
    private static final String LOCAL = "LOCAL";
    private static final String CLOUDINARY = "CLOUDINARY";
    private final AttachmentRepository attachmentRepository;
    private final AttachmentUploadReservationRepository reservationRepository;
    private final IncidentRepository incidentRepository;
    private final Path storageDirectory;

    public AttachmentPersistenceService(AttachmentRepository attachmentRepository,
                                        AttachmentUploadReservationRepository reservationRepository,
                                        IncidentRepository incidentRepository,
                                        @Value("${urbanpulse.attachments.directory:uploads/attachments}") String directory) {
        this.attachmentRepository = attachmentRepository;
        this.reservationRepository = reservationRepository;
        this.incidentRepository = incidentRepository;
        this.storageDirectory = Paths.get(directory).toAbsolutePath().normalize();
    }

    @Transactional
    public AttachmentResponse savePdf(UUID incidentId, UUID reportId, String filename, byte[] content) {
        Incident incident = lockIncident(incidentId);
        enforceCapacity(incidentId, 0L);
        Attachment attachment = new Attachment();
        attachment.setIncident(incident);
        attachment.setReportId(reportId);
        attachment.setFilename(filename);
        attachment.setContentType("application/pdf");
        attachment.setSize((long) content.length);
        attachment.setStorageLocation(UUID.randomUUID().toString());
        attachment.setStorageProvider(LOCAL);
        attachment.setCreatedAt(LocalDateTime.now());

        Path destination = storageDirectory.resolve(attachment.getStorageLocation()).normalize();
        if (!destination.startsWith(storageDirectory)) throw new IllegalArgumentException("Ruta de archivo no válida");
        try {
            Files.createDirectories(storageDirectory);
            Files.write(destination, content);
            return toResponse(attachmentRepository.saveAndFlush(attachment));
        } catch (IOException | RuntimeException ex) {
            try { Files.deleteIfExists(destination); } catch (IOException cleanupError) { ex.addSuppressed(cleanupError); }
            throw new IllegalStateException("No se pudo almacenar el archivo", ex);
        }
    }

    @Transactional
    public AttachmentResponse saveCloudinaryImage(UUID incidentId, UUID reportId, String publicId,
                                                   String filename, ImageStorage.StoredImage image) {
        Incident incident = lockIncident(incidentId);
        LocalDateTime now = LocalDateTime.now();
        AttachmentUploadReservation reservation = reservationRepository
                .findByPublicIdAndIncidentIdAndExpiresAtAfter(publicId, incidentId, now)
                .orElseThrow(() -> new IllegalArgumentException("La reserva de subida ha caducado o no existe."));
        enforceCapacity(incidentId, 1L);

        Attachment attachment = new Attachment();
        attachment.setIncident(incident);
        attachment.setReportId(reportId);
        attachment.setFilename(filename);
        attachment.setContentType(image.getContentType());
        attachment.setSize(image.getBytes());
        attachment.setCreatedAt(now);
        // Keep the non-null legacy column populated for older database schemas.
        attachment.setStorageLocation(UUID.randomUUID().toString());
        attachment.setStorageProvider(CLOUDINARY);
        attachment.setCloudinaryPublicId(image.getPublicId());
        attachment.setCloudinaryAssetId(image.getAssetId());
        attachment.setSecureUrl(image.getSecureUrl());
        attachment.setImageWidth(image.getWidth());
        attachment.setImageHeight(image.getHeight());

        Attachment saved = attachmentRepository.saveAndFlush(attachment);
        reservationRepository.delete(reservation);
        return toResponse(saved);
    }

    private void enforceCapacity(UUID incidentId, long reservationsBeingConsumed) {
        long attachments = attachmentRepository.countByIncidentId(incidentId);
        long activeReservations = reservationRepository.countByIncidentIdAndExpiresAtAfter(
                incidentId, LocalDateTime.now());
        if (attachments + activeReservations - reservationsBeingConsumed
                >= AttachmentUploadReservationService.MAX_ATTACHMENTS) {
            throw new IllegalArgumentException("Una incidencia admite como máximo 4 evidencias, incluidas las cargas pendientes.");
        }
    }

    private Incident lockIncident(UUID incidentId) {
        Incident incident = incidentRepository.findByIdForUpdate(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("Incidencia no encontrada: " + incidentId));
        // Merged while the file was being uploaded: its reports are no longer here (ADR-27).
        if (incident.getStatus() == IncidentStatus.MERGED) {
            throw new IncidentStateConflictException(
                    "La incidencia se acaba de fusionar con otra. Vuelve a subir el archivo.");
        }
        return incident;
    }

    private AttachmentResponse toResponse(Attachment attachment) {
        AttachmentResponse response = new AttachmentResponse();
        response.setId(attachment.getId());
        response.setIncidentId(attachment.getIncidentId());
        response.setFilename(attachment.getFilename());
        response.setContentType(attachment.getContentType());
        response.setSize(attachment.getSize());
        response.setCreatedAt(attachment.getCreatedAt());
        if (CLOUDINARY.equalsIgnoreCase(attachment.getStorageProvider())) {
            response.setUrl(attachment.getSecureUrl());
            response.setThumbnailUrl(attachment.getSecureUrl().replace(
                    "/image/upload/", "/image/upload/f_auto,q_auto,w_800,h_600,c_limit/"));
            response.setImageWidth(attachment.getImageWidth());
            response.setImageHeight(attachment.getImageHeight());
        }
        return response;
    }
}
