package com.urbanpulse.entity;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;
import java.time.LocalDateTime;

/** Durable slot for an image upload, also used to reconcile abandoned Cloudinary assets. */
@Entity
@Table(name = "attachment_upload_reservations")
public class AttachmentUploadReservation {
    @Id
    @Column(name = "public_id", length = 255, nullable = false)
    private String publicId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "cleanup_attempts", nullable = false)
    private int cleanupAttempts;

    @Column(name = "last_cleanup_error", length = 1000)
    private String lastCleanupError;

    public String getPublicId() { return publicId; }
    public void setPublicId(String publicId) { this.publicId = publicId; }
    public Incident getIncident() { return incident; }
    public void setIncident(Incident incident) { this.incident = incident; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public int getCleanupAttempts() { return cleanupAttempts; }
    public void setCleanupAttempts(int cleanupAttempts) { this.cleanupAttempts = cleanupAttempts; }
    public String getLastCleanupError() { return lastCleanupError; }
    public void setLastCleanupError(String lastCleanupError) { this.lastCleanupError = lastCleanupError; }
}
