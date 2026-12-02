package com.urbanpulse.service;

import com.urbanpulse.dto.AttachmentResponse;
import com.urbanpulse.dto.CloudinaryUploadConfirmationRequest;
import com.urbanpulse.dto.CloudinaryUploadSignatureResponse;
import com.urbanpulse.entity.Attachment;
import com.urbanpulse.exception.ImageStorageUnavailableException;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.repository.AttachmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AttachmentService {

    private static final long MAX_SIZE = 10L * 1024L * 1024L;
    private static final long MAX_ATTACHMENTS = 4L;
    private static final String LOCAL = "LOCAL";
    private static final String CLOUDINARY = "CLOUDINARY";
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "application/pdf");

    private final AttachmentRepository attachmentRepository;
    private final IncidentRepository incidentRepository;
    private final ObjectProvider<ImageStorage> imageStorageProvider;
    private final Path storageDirectory;

    public AttachmentService(AttachmentRepository attachmentRepository,
                             IncidentRepository incidentRepository,
                             ObjectProvider<ImageStorage> imageStorageProvider,
                             @Value("${urbanpulse.attachments.directory:uploads/attachments}") String directory) {
        this.attachmentRepository = attachmentRepository;
        this.incidentRepository = incidentRepository;
        this.imageStorageProvider = imageStorageProvider;
        this.storageDirectory = Paths.get(directory).toAbsolutePath().normalize();
    }

    @Transactional
    public AttachmentResponse upload(UUID incidentId, MultipartFile file) {
        ensureIncidentExists(incidentId);
        if (attachmentRepository.countByIncidentId(incidentId) >= MAX_ATTACHMENTS) {
            throw new IllegalArgumentException("Una incidencia admite como máximo 4 evidencias");
        }
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Selecciona un archivo no vacío");
        if (file.getSize() > MAX_SIZE) throw new IllegalArgumentException("El archivo supera el máximo de 10 MB");

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo leer el archivo", ex);
        }
        String detectedType = detectContentType(content);
        String declaredType = file.getContentType();
        if (detectedType == null || !ALLOWED_TYPES.contains(detectedType)
                || !detectedType.equalsIgnoreCase(declaredType == null ? "" : declaredType)) {
            throw new IllegalArgumentException("Tipo de archivo no permitido o contenido no válido. Usa JPG, PNG, WEBP o PDF");
        }

        String originalName = Paths.get(StringUtils.cleanPath(file.getOriginalFilename() == null
                ? "evidencia" : file.getOriginalFilename())).getFileName().toString();
        if (!StringUtils.hasText(originalName) || originalName.contains("..") || originalName.length() > 255) {
            throw new IllegalArgumentException("Nombre de archivo no válido");
        }

        if (detectedType.startsWith("image/")) {
            throw new IllegalArgumentException("Las imágenes se suben directamente a Cloudinary; vuelve a intentarlo desde la aplicación.");
        }
        return savePdfLocally(incidentId, originalName, detectedType, content);
    }

    public CloudinaryUploadSignatureResponse createImageUploadSignature(UUID incidentId) {
        ensureIncidentExists(incidentId);
        ensureAttachmentCapacity(incidentId);
        return getImageStorage().createUploadSignature(incidentId);
    }

    @Transactional
    public AttachmentResponse confirmImageUpload(UUID incidentId, CloudinaryUploadConfirmationRequest request) {
        ensureIncidentExists(incidentId);
        String filename = cleanFilename(request.getFilename());
        ImageStorage imageStorage = getImageStorage();
        ImageStorage.StoredImage image = imageStorage.verifyUpload(incidentId, request);
        try {
            ensureAttachmentCapacity(incidentId);
        } catch (IllegalArgumentException capacityError) {
            imageStorage.delete(image.getPublicId());
            throw capacityError;
        }

        Attachment attachment = new Attachment();
        attachment.setIncidentId(incidentId);
        attachment.setFilename(filename);
        attachment.setContentType(image.getContentType());
        attachment.setSize(image.getBytes());
        attachment.setCreatedAt(LocalDateTime.now());
        // Keep the non-null legacy column populated for existing database schemas.
        attachment.setStorageLocation(UUID.randomUUID().toString());
        attachment.setStorageProvider(CLOUDINARY);
        attachment.setCloudinaryPublicId(image.getPublicId());
        attachment.setCloudinaryAssetId(image.getAssetId());
        attachment.setSecureUrl(image.getSecureUrl());
        attachment.setImageWidth(image.getWidth());
        attachment.setImageHeight(image.getHeight());

        try {
            return toResponse(attachmentRepository.saveAndFlush(attachment));
        } catch (RuntimeException databaseError) {
            imageStorage.delete(image.getPublicId());
            throw databaseError;
        }
    }

    private void ensureAttachmentCapacity(UUID incidentId) {
        if (attachmentRepository.countByIncidentId(incidentId) >= MAX_ATTACHMENTS) {
            throw new IllegalArgumentException("Una incidencia admite como máximo 4 evidencias");
        }
    }

    private String cleanFilename(String filename) {
        String cleaned = Paths.get(StringUtils.cleanPath(filename == null ? "evidencia" : filename))
                .getFileName().toString();
        if (!StringUtils.hasText(cleaned) || cleaned.contains("..") || cleaned.length() > 255) {
            throw new IllegalArgumentException("Nombre de archivo no válido");
        }
        return cleaned;
    }

    private ImageStorage getImageStorage() {
        ImageStorage storage = imageStorageProvider.getIfAvailable();
        if (storage == null) {
            throw new ImageStorageUnavailableException("El almacenamiento de imágenes no está configurado. Define CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY y CLOUDINARY_API_SECRET.");
        }
        return storage;
    }

    private AttachmentResponse savePdfLocally(UUID incidentId, String filename,
                                               String contentType, byte[] content) {

        Attachment attachment = new Attachment();
        attachment.setIncidentId(incidentId);
        attachment.setFilename(filename);
        attachment.setContentType(contentType);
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
            try { Files.deleteIfExists(destination); } catch (IOException ignored) { }
            throw new IllegalStateException("No se pudo almacenar el archivo", ex);
        }
    }

    @Transactional(readOnly = true)
    public List<AttachmentResponse> list(UUID incidentId) {
        ensureIncidentExists(incidentId);
        return attachmentRepository.findByIncidentIdOrderByCreatedAtAsc(incidentId)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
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
        if (!Files.isRegularFile(path)) throw new ResourceNotFoundException("El archivo adjunto ya no está disponible");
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
