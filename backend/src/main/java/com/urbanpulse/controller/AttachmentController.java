package com.urbanpulse.controller;

import com.urbanpulse.dto.AttachmentResponse;
import com.urbanpulse.dto.CloudinaryUploadConfirmationRequest;
import com.urbanpulse.dto.CloudinaryUploadSignatureResponse;
import com.urbanpulse.entity.Attachment;
import com.urbanpulse.service.AttachmentService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.validation.constraints.NotNull;
import javax.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/incidents/{incidentId}/attachments")
public class AttachmentController {

    private final AttachmentService attachmentService;

    public AttachmentController(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AttachmentResponse> upload(@PathVariable UUID incidentId,
                                                      @RequestParam("file") @NotNull MultipartFile file) {
        return ResponseEntity.status(201).body(attachmentService.upload(incidentId, file));
    }

    @PostMapping("/signature")
    public ResponseEntity<CloudinaryUploadSignatureResponse> createImageUploadSignature(
            @PathVariable UUID incidentId) {
        return ResponseEntity.ok(attachmentService.createImageUploadSignature(incidentId));
    }

    @PostMapping("/confirm")
    public ResponseEntity<AttachmentResponse> confirmImageUpload(
            @PathVariable UUID incidentId,
            @Valid @RequestBody CloudinaryUploadConfirmationRequest request) {
        return ResponseEntity.status(201).body(attachmentService.confirmImageUpload(incidentId, request));
    }

    @GetMapping
    public ResponseEntity<List<AttachmentResponse>> list(@PathVariable UUID incidentId) {
        return ResponseEntity.ok(attachmentService.list(incidentId));
    }

    @GetMapping("/{attachmentId}")
    public ResponseEntity<?> download(@PathVariable UUID incidentId,
                                      @PathVariable UUID attachmentId) throws IOException {
        Attachment attachment = attachmentService.downloadMetadata(incidentId, attachmentId);
        if (attachmentService.isCloudinary(attachment)) {
            java.net.URI imageUrl = java.net.URI.create(attachment.getSecureUrl());
            if (!"https".equalsIgnoreCase(imageUrl.getScheme())
                    || !"res.cloudinary.com".equalsIgnoreCase(imageUrl.getHost())) {
                throw new IllegalStateException("La URL de Cloudinary guardada no es válida");
            }
            return ResponseEntity.status(302).location(imageUrl).build();
        }
        Path path = attachmentService.resolveStoredFile(attachment);
        MediaType type;
        try { type = MediaType.parseMediaType(attachment.getContentType()); }
        catch (IllegalArgumentException ex) { type = MediaType.APPLICATION_OCTET_STREAM; }
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(attachment.getFilename(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(type)
                .contentLength(attachment.getSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(new FileSystemResource(path));
    }
}
