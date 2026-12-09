package com.urbanpulse.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.urbanpulse.exception.ImageStorageUnavailableException;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

/** Uploads validated image bytes to Cloudinary using server credentials. */
public class CloudinaryImageStorage implements ImageStorage {
    private final Cloudinary cloudinary;

    public CloudinaryImageStorage(Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
    }

    @Override
    public StoredImage upload(UUID incidentId, String publicId, byte[] content) {
        String expectedPrefix = "urbanpulse/incidents/" + incidentId + "/";
        if (content == null || !publicId.startsWith(expectedPrefix)
                || !isServerGeneratedPublicId(publicId, expectedPrefix)) {
            throw new IllegalArgumentException("Identificador de imagen no válido.");
        }

        Map<?, ?> asset;
        try {
            asset = cloudinary.uploader().upload(content, ObjectUtils.asMap(
                    "public_id", publicId,
                    "overwrite", false,
                    "resource_type", "image",
                    "allowed_formats", Arrays.asList("jpg", "jpeg", "png", "webp")));
        } catch (Exception ex) {
            throw new ImageStorageUnavailableException(
                    "No se pudo guardar la imagen en Cloudinary. Puedes intentarlo de nuevo.", ex);
        }

        String actualPublicId = value(asset, "public_id");
        String secureUrl = value(asset, "secure_url");
        String contentType = contentTypeForFormat(value(asset, "format"));
        long bytes = number(asset, "bytes", -1L);
        int width = (int) number(asset, "width", -1L);
        int height = (int) number(asset, "height", -1L);
        if (!publicId.equals(actualPublicId) || !StringUtils.hasText(contentType)
                || bytes < 0 || bytes > 10L * 1024L * 1024L || width <= 0 || height <= 0
                || !isCloudinarySecureUrl(secureUrl)) {
            delete(publicId);
            throw new IllegalArgumentException(
                    "La imagen debe ser JPG, PNG o WEBP, incluir dimensiones válidas y no superar 10 MB.");
        }
        return new StoredImage(publicId, value(asset, "asset_id"), secureUrl,
                contentType, bytes, width, height);
    }

    @Override
    public void delete(String publicId) {
        try {
            Map<?, ?> result = cloudinary.uploader().destroy(publicId,
                    ObjectUtils.asMap("resource_type", "image", "invalidate", true));
            String status = value(result, "result");
            if (!"ok".equalsIgnoreCase(status) && !"not found".equalsIgnoreCase(status)) {
                throw new IllegalStateException("Cloudinary devolvió el resultado de borrado: " + status);
            }
        } catch (Exception ex) {
            throw new ImageStorageUnavailableException(
                    "No se pudo borrar el activo remoto de Cloudinary: " + publicId, ex);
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
