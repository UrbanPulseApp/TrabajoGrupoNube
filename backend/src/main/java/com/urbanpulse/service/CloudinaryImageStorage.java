package com.urbanpulse.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.urbanpulse.dto.CloudinaryUploadConfirmationRequest;
import com.urbanpulse.dto.CloudinaryUploadSignatureResponse;
import com.urbanpulse.exception.ImageStorageUnavailableException;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class CloudinaryImageStorage implements ImageStorage {
    private static final long MAX_SIZE = 10L * 1024L * 1024L;
    private final Cloudinary cloudinary;

    public CloudinaryImageStorage(Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
    }

    @Override
    public CloudinaryUploadSignatureResponse createUploadSignature(UUID incidentId) {
        long timestamp = System.currentTimeMillis() / 1000L;
        String publicId = "urbanpulse/incidents/" + incidentId + "/" + UUID.randomUUID();
        Map<String, Object> params = new HashMap<>();
        params.put("timestamp", timestamp);
        params.put("public_id", publicId);
        String signature = cloudinary.apiSignRequest(params,
                cloudinary.config.apiSecret, cloudinary.config.signatureVersion);

        CloudinaryUploadSignatureResponse response = new CloudinaryUploadSignatureResponse();
        response.setCloudName(cloudinary.config.cloudName);
        response.setApiKey(cloudinary.config.apiKey);
        response.setTimestamp(timestamp);
        response.setPublicId(publicId);
        response.setSignature(signature);
        return response;
    }

    @Override
    public StoredImage verifyUpload(UUID incidentId, CloudinaryUploadConfirmationRequest request) {
        String publicId = request.getPublicId();
        String expectedPrefix = "urbanpulse/incidents/" + incidentId + "/";
        if (!publicId.startsWith(expectedPrefix)
                || !isServerGeneratedPublicId(publicId, expectedPrefix)
                || !cloudinary.verifyApiResponseSignature(publicId,
                request.getVersion().toString(), request.getSignature())) {
            throw new IllegalArgumentException("La respuesta de Cloudinary no es válida para esta incidencia.");
        }

        Map<?, ?> asset;
        try {
            asset = cloudinary.api().resource(publicId,
                    ObjectUtils.asMap("resource_type", "image", "type", "upload"));
        } catch (Exception ex) {
            throw new ImageStorageUnavailableException(
                    "No se pudo verificar la imagen en Cloudinary. Puedes intentarlo de nuevo.", ex);
        }

        String actualPublicId = value(asset, "public_id");
        String secureUrl = value(asset, "secure_url");
        String contentType = contentTypeForFormat(value(asset, "format"));
        long bytes = number(asset, "bytes", -1L);
        int width = (int) number(asset, "width", -1L);
        int height = (int) number(asset, "height", -1L);
        if (!publicId.equals(actualPublicId) || !StringUtils.hasText(contentType)
                || bytes < 0 || bytes > MAX_SIZE || width <= 0 || height <= 0
                || !isCloudinarySecureUrl(secureUrl)) {
            delete(publicId);
            throw new IllegalArgumentException("La imagen debe ser JPG, PNG o WEBP, incluir dimensiones válidas y no superar 10 MB.");
        }
        return new StoredImage(publicId, value(asset, "asset_id"), secureUrl,
                contentType, bytes, width, height);
    }

    @Override
    public void delete(String publicId) {
        try {
            cloudinary.uploader().destroy(publicId,
                    ObjectUtils.asMap("resource_type", "image", "invalidate", true));
        } catch (Exception ignored) {
            // An orphaned asset can be reconciled in Cloudinary's asset inventory.
        }
    }

    private String contentTypeForFormat(String format) {
        if (format == null) return null;
        switch (format.toLowerCase()) {
            case "jpg":
            case "jpeg": return "image/jpeg";
            case "png": return "image/png";
            case "webp": return "image/webp";
            default: return null;
        }
    }

    private boolean isCloudinarySecureUrl(String url) {
        if (!StringUtils.hasText(url)) return false;
        try {
            URI uri = URI.create(url);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "res.cloudinary.com".equalsIgnoreCase(uri.getHost());
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private boolean isServerGeneratedPublicId(String publicId, String expectedPrefix) {
        try {
            UUID.fromString(publicId.substring(expectedPrefix.length()));
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private String value(Map<?, ?> values, String key) {
        Object value = values.get(key);
        return value == null ? null : value.toString();
    }

    private long number(Map<?, ?> values, String key, long fallback) {
        Object value = values.get(key);
        return value instanceof Number ? ((Number) value).longValue() : fallback;
    }
}
