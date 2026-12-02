package com.urbanpulse.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;

public class CloudinaryUploadConfirmationRequest {
    @NotBlank
    private String filename;

    @NotBlank
    private String publicId;

    @NotNull
    @Positive
    private Long version;

    @NotBlank
    private String signature;

    public String getFilename() { return filename; }
    public void setFilename(String filename) { this.filename = filename; }
    public String getPublicId() { return publicId; }
    public void setPublicId(String publicId) { this.publicId = publicId; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }
}
