package com.urbanpulse.service;

import com.urbanpulse.dto.AttachmentResponse;
import com.urbanpulse.entity.Attachment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.Report;
import com.urbanpulse.exception.ImageStorageUnavailableException;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.ReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AttachmentService {
    private static final Logger log = LoggerFactory.getLogger(AttachmentService.class);
    private static final long MAX_SIZE = 10L * 1024L * 1024L;
    private static final String CLOUDINARY = "CLOUDINARY";
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "application/pdf");

    private final AttachmentRepository attachmentRepository;
    private final IncidentRepository incidentRepository;
    private final ReportRepository reportRepository;
    private final CurrentUserProvider currentUserProvider;
    private final ObjectProvider<ImageStorage> imageStorageProvider;
    private final AttachmentUploadReservationService reservationService;
    private final AttachmentPersistenceService persistenceService;
    private final Path storageDirectory;

    public AttachmentService(AttachmentRepository attachmentRepository,
                             IncidentRepository incidentRepository,
                             ReportRepository reportRepository,
                             CurrentUserProvider currentUserProvider,
                             ObjectProvider<ImageStorage> imageStorageProvider,
                             AttachmentUploadReservationService reservationService,
                             AttachmentPersistenceService persistenceService,
                             @Value("${urbanpulse.attachments.directory:uploads/attachments}") String directory) {
        this.attachmentRepository = attachmentRepository;
        this.incidentRepository = incidentRepository;
        this.reportRepository = reportRepository;
        this.currentUserProvider = currentUserProvider;
        this.imageStorageProvider = imageStorageProvider;
        this.reservationService = reservationService;
        this.persistenceService = persistenceService;
        this.storageDirectory = Paths.get(directory).toAbsolutePath().normalize();
    }

    /**
     * @param reportId report the file belongs to, or null when it is added to the incident itself
     */
    public AttachmentResponse upload(UUID requestedIncidentId, UUID reportId, MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Selecciona un archivo no vacío");
        if (file.getSize() > MAX_SIZE) throw new IllegalArgumentException("El archivo supera el máximo de 10 MB");

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo leer el archivo", ex);
        }
        if (content.length == 0) throw new IllegalArgumentException("Selecciona un archivo no vacío");
        if (content.length > MAX_SIZE) throw new IllegalArgumentException("El archivo supera el máximo de 10 MB");

        String detectedType = detectContentType(content);
        String declaredType = file.getContentType();
        if (detectedType == null || !ALLOWED_TYPES.contains(detectedType)
                || !detectedType.equalsIgnoreCase(declaredType == null ? "" : declaredType)) {
            throw new IllegalArgumentException("Tipo de archivo no permitido o contenido no válido. Usa JPG, PNG, WEBP o PDF");
        }

        String filename = cleanFilename(file.getOriginalFilename());
        UUID incidentId = followMerges(requestedIncidentId);
        if (reportId != null) {
            checkOwnReport(incidentId, reportId);
        }
        if ("application/pdf".equals(detectedType)) {
            return persistenceService.savePdf(incidentId, reportId, filename, content);
        }
        return uploadImage(incidentId, reportId, filename, content);
    }

    // The files are sent after the report, so an operator may have merged the incident in between: they
    // go with the report to the incident that absorbed it (ADR-27).
    private UUID followMerges(UUID incidentId) {
        UUID current = incidentId;
        Optional<UUID> absorbedBy = findAbsorbingIncident(current);
        while (absorbedBy.isPresent()) {
            current = absorbedBy.get();
            absorbedBy = findAbsorbingIncident(current);
        }
        return current;
    }

    private Optional<UUID> findAbsorbingIncident(UUID incidentId) {
        return incidentRepository.findById(incidentId).map(Incident::getMergedIntoIncidentId);
    }

    // Only the author of a report can add files to it.
    private void checkOwnReport(UUID incidentId, UUID reportId) {
        Report report = reportRepository.findByIdAndIncident_Id(reportId, incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("Reporte no encontrado: " + reportId));
        boolean isAuthor = currentUserProvider.getCurrentUserId()
                .filter(userId -> userId.equals(report.getReporterId()))
                .isPresent();
        if (!isAuthor) {
            throw new AccessDeniedException("Only the author of the report can attach files to it");
        }
    }

    private AttachmentResponse uploadImage(UUID incidentId, UUID reportId, String filename, byte[] content) {
        ImageStorage imageStorage = getImageStorage();
        String publicId = "urbanpulse/incidents/" + incidentId + "/" + UUID.randomUUID();
        reservationService.reserve(incidentId, publicId);
        try {
            ImageStorage.StoredImage image = imageStorage.upload(incidentId, publicId, content);
            return persistenceService.saveCloudinaryImage(incidentId, reportId, publicId, filename, image);
        } catch (RuntimeException uploadOrDatabaseFailure) {
            try {
                imageStorage.delete(publicId);
                reservationService.removeAfterSuccessfulCleanup(publicId);
            } catch (RuntimeException cleanupFailure) {
                try {
                    reservationService.recordCleanupFailure(publicId, cleanupFailure);
                } catch (RuntimeException persistenceFailure) {
                    cleanupFailure.addSuppressed(persistenceFailure);
                }
                log.warn("Cloudinary cleanup for {} failed; durable reservation retained for retry.", publicId, cleanupFailure);
            }
            throw uploadOrDatabaseFailure;
        }
    }

    private String cleanFilename(String originalFilename) {
        String cleaned = Paths.get(StringUtils.cleanPath(originalFilename == null
                ? "evidencia" : originalFilename)).getFileName().toString();
        if (!StringUtils.hasText(cleaned) || cleaned.contains("..") || cleaned.length() > 255) {
            throw new IllegalArgumentException("Nombre de archivo no válido");
        }
        return cleaned;
    }

    private ImageStorage getImageStorage() {
        ImageStorage storage = imageStorageProvider.getIfAvailable();
        if (storage == null) {
            throw new ImageStorageUnavailableException(
                    "El almacenamiento de imágenes no está configurado. Define CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY y CLOUDINARY_API_SECRET.");
        }
        return storage;
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<AttachmentResponse> list(UUID incidentId) {
        ensureIncidentExists(incidentId);
        return attachmentRepository.findByIncidentIdOrderByCreatedAtAsc(incidentId)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Attachment downloadMetadata(UUID incidentId, UUID attachmentId) {
        ensureIncidentExists(incidentId);
        return attachmentRepository.findByIdAndIncidentId(attachmentId, incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("Adjunto no encontrado: " + attachmentId));
    }

    public Path resolveStoredFile(Attachment attachment) {
        if (isCloudinary(attachment)) {
            throw new IllegalArgumentException("La imagen está almacenada en Cloudinary y no en el disco local");
        }
        Path path = storageDirectory.resolve(attachment.getStorageLocation()).normalize();
        if (!path.startsWith(storageDirectory)) throw new IllegalStateException("Ruta de archivo no válida");
        if (!java.nio.file.Files.isRegularFile(path)) throw new ResourceNotFoundException("El archivo adjunto ya no está disponible");
        return path;
    }

    public boolean isCloudinary(Attachment attachment) {
        return CLOUDINARY.equalsIgnoreCase(attachment.getStorageProvider());
    }

    private void ensureIncidentExists(UUID incidentId) {
        if (!incidentRepository.existsById(incidentId)) {
            throw new ResourceNotFoundException("Incidencia no encontrada: " + incidentId);
        }
    }

    private AttachmentResponse toResponse(Attachment attachment) {
        AttachmentResponse response = new AttachmentResponse();
        response.setId(attachment.getId());
        response.setIncidentId(attachment.getIncidentId());
        response.setFilename(attachment.getFilename());
        response.setContentType(attachment.getContentType());
        response.setSize(attachment.getSize());
        response.setCreatedAt(attachment.getCreatedAt());
        if (isCloudinary(attachment)) {
            response.setUrl(attachment.getSecureUrl());
            response.setThumbnailUrl(attachment.getSecureUrl().replace(
                    "/image/upload/", "/image/upload/f_auto,q_auto,w_800,h_600,c_limit/"));
            response.setImageWidth(attachment.getImageWidth());
            response.setImageHeight(attachment.getImageHeight());
        }
        return response;
    }

    private String detectContentType(byte[] content) {
        if (content.length >= 3 && (content[0] & 0xFF) == 0xFF
                && (content[1] & 0xFF) == 0xD8 && (content[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (content.length >= 8 && (content[0] & 0xFF) == 0x89
                && content[1] == 'P' && content[2] == 'N' && content[3] == 'G'
                && (content[4] & 0xFF) == 0x0D && (content[5] & 0xFF) == 0x0A
                && (content[6] & 0xFF) == 0x1A && (content[7] & 0xFF) == 0x0A) return "image/png";
        if (content.length >= 12 && content[0] == 'R' && content[1] == 'I'
                && content[2] == 'F' && content[3] == 'F'
                && content[8] == 'W' && content[9] == 'E' && content[10] == 'B' && content[11] == 'P') return "image/webp";
        if (content.length >= 5 && content[0] == '%' && content[1] == 'P'
                && content[2] == 'D' && content[3] == 'F' && content[4] == '-') return "application/pdf";
        return null;
    }
}
