package com.urbanpulse.service;

import com.urbanpulse.dto.CloudinaryUploadConfirmationRequest;
import com.urbanpulse.dto.CloudinaryUploadSignatureResponse;

import java.util.UUID;

/** Storage boundary for incident images; keeps provider SDK details out of the domain service. */
public interface ImageStorage {
    CloudinaryUploadSignatureResponse createUploadSignature(UUID incidentId);
    StoredImage verifyUpload(UUID incidentId, CloudinaryUploadConfirmationRequest request);
    void delete(String publicId);

    final class StoredImage {
        private final String publicId;
        private final String assetId;
        private final String secureUrl;
        private final String contentType;
        private final long bytes;
        private final int width;
        private final int height;

        public StoredImage(String publicId, String assetId, String secureUrl, String contentType,
                           long bytes, int width, int height) {
            this.publicId = publicId;
            this.assetId = assetId;
            this.secureUrl = secureUrl;
            this.contentType = contentType;
            this.bytes = bytes;
            this.width = width;
            this.height = height;
        }

        public String getPublicId() { return publicId; }
        public String getAssetId() { return assetId; }
        public String getSecureUrl() { return secureUrl; }
        public String getContentType() { return contentType; }
        public long getBytes() { return bytes; }
        public int getWidth() { return width; }
        public int getHeight() { return height; }
    }
}
