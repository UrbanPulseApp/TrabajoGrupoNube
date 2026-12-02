package com.urbanpulse.dto;

public class CloudinaryUploadSignatureResponse {
    private String cloudName;
    private String apiKey;
    private long timestamp;
    private String publicId;
    private String signature;

    public String getCloudName() { return cloudName; }
    public void setCloudName(String cloudName) { this.cloudName = cloudName; }
    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
    public String getPublicId() { return publicId; }
    public void setPublicId(String publicId) { this.publicId = publicId; }
    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }
}
