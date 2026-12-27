package com.urbanpulse.context.entity;

import com.urbanpulse.context.enums.SyncResult;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.Id;
import javax.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "source_sync_states")
public class SourceSyncState {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "source", nullable = false, length = 50)
    private String source;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "last_success_at")
    private Instant lastSuccessAt;

    @Column(name = "resource_version", length = 255)
    private String resourceVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false, length = 20)
    private SyncResult result;

    @Column(name = "valid_records", nullable = false)
    private int validRecords;

    @Column(name = "rejected_records", nullable = false)
    private int rejectedRecords;

    @Column(name = "resource_url", length = 500)
    private String resourceUrl;

    @Column(name = "license", length = 100)
    private String license;

    @Column(name = "attribution", length = 200)
    private String attribution;

    @Column(name = "etag", length = 255)
    private String etag;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected SourceSyncState() {
    }

    public SourceSyncState(String source) {
        this(source, null, null, null, SyncResult.PENDING, 0, 0);
    }

    public SourceSyncState(String source, Instant lastAttemptAt, Instant lastSuccessAt,
                           String resourceVersion, SyncResult result, int validRecords, int rejectedRecords) {
        this.source = source;
        this.lastAttemptAt = lastAttemptAt;
        this.lastSuccessAt = lastSuccessAt;
        this.resourceVersion = resourceVersion;
        this.result = result;
        this.validRecords = validRecords;
        this.rejectedRecords = rejectedRecords;
    }

    public void recordSnapshot(Instant checkedAt, String resourceVersion, int validRecords, int rejectedRecords) {
        recordUnchanged(checkedAt);
        this.resourceVersion = resourceVersion;
        this.validRecords = validRecords;
        this.rejectedRecords = rejectedRecords;
    }

    public void recordUnchanged(Instant checkedAt) {
        this.lastAttemptAt = checkedAt;
        this.lastSuccessAt = checkedAt;
        this.result = SyncResult.SUCCESS;
    }

    public void recordFailure(Instant attemptedAt) {
        this.lastAttemptAt = attemptedAt;
        this.result = SyncResult.FAILURE;
    }

    public void updateProvenance(String resourceUrl, String license, String attribution, String etag,
                                 Instant publishedAt) {
        this.resourceUrl = resourceUrl;
        this.license = license;
        this.attribution = attribution;
        this.etag = etag;
        this.publishedAt = publishedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getSource() {
        return source;
    }

    public Instant getLastAttemptAt() {
        return lastAttemptAt;
    }

    public Instant getLastSuccessAt() {
        return lastSuccessAt;
    }

    public String getResourceVersion() {
        return resourceVersion;
    }

    public SyncResult getResult() {
        return result;
    }

    public int getValidRecords() {
        return validRecords;
    }

    public int getRejectedRecords() {
        return rejectedRecords;
    }

    public String getResourceUrl() {
        return resourceUrl;
    }

    public String getLicense() {
        return license;
    }

    public String getAttribution() {
        return attribution;
    }

    public String getEtag() {
        return etag;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }
}
