package com.urbanpulse.audit.service;

import com.urbanpulse.audit.domain.AuditEventEnvelope;
import com.urbanpulse.audit.repository.AuditEventWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Stores each event exactly once, whatever the number of deliveries (ADR-35).
@Service
public class AuditEventIngestionService {

    private final AuditEventWriter auditEventWriter;

    public AuditEventIngestionService(AuditEventWriter auditEventWriter) {
        this.auditEventWriter = auditEventWriter;
    }

    @Transactional
    public IngestionResult ingest(AuditEventEnvelope event) {
        return auditEventWriter.insert(event) == 0 ? IngestionResult.DUPLICATE : IngestionResult.STORED;
    }
}
