package com.urbanpulse.audit.service;

import com.urbanpulse.audit.domain.AuditEventEnvelope;
import com.urbanpulse.audit.domain.AuditEventTypes;
import com.urbanpulse.audit.repository.AuditEventWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Stores each event exactly once, whatever the number of deliveries (ADR-35), and updates the
// projection derived from it in the same transaction (ADR-36).
@Service
public class AuditEventIngestionService {

    private final AuditEventWriter auditEventWriter;
    private final IncidentStatusProjectionService projectionService;

    public AuditEventIngestionService(AuditEventWriter auditEventWriter,
                                      IncidentStatusProjectionService projectionService) {
        this.auditEventWriter = auditEventWriter;
        this.projectionService = projectionService;
    }

    @Transactional
    public IngestionResult ingest(AuditEventEnvelope event) {
        if (auditEventWriter.insert(event) == 0) {
            return IngestionResult.DUPLICATE;
        }
        if (AuditEventTypes.isIncidentStatusEvent(event.getEventType()) && event.getIncidentId() != null) {
            projectionService.rebuildIncident(event.getIncidentId());
        }
        return IngestionResult.STORED;
    }
}
