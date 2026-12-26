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

/** Result of the last extraction of each source; the basis for its freshness (ADR-30, ADR-33). */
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

    protected SourceSyncState() {
        // Required by JPA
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
}
