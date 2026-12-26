package com.urbanpulse.audit.service;

import com.urbanpulse.audit.api.dto.AuditEventResponse;
import com.urbanpulse.audit.domain.AuditEventFilter;
import com.urbanpulse.audit.pagination.PageParameters;
import com.urbanpulse.audit.repository.AuditEventReader;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

// Paginated queries over the audit log, newest events first (ADR-20).
@Service
public class AuditEventQueryService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "occurredAt");

    private final AuditEventReader auditEventReader;

    public AuditEventQueryService(AuditEventReader auditEventReader) {
        this.auditEventReader = auditEventReader;
    }

    @Transactional(readOnly = true)
    public Page<AuditEventResponse> findEvents(AuditEventFilter filter, int page, int size) {
        return auditEventReader.find(filter, PageParameters.of(page, size, NEWEST_FIRST));
    }

    // An unknown incident returns an empty page: this service only knows the events it has received
    // and the monolith is the authority on which incidents exist (ADR-36).
    @Transactional(readOnly = true)
    public Page<AuditEventResponse> findIncidentHistory(UUID incidentId, int page, int size) {
        return findEvents(AuditEventFilter.byIncident(incidentId), page, size);
    }
}
