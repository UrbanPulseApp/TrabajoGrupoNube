package com.urbanpulse.audit.api;

import com.urbanpulse.audit.api.dto.AuditEventResponse;
import com.urbanpulse.audit.domain.AuditEventFilter;
import com.urbanpulse.audit.pagination.PageParameters;
import com.urbanpulse.audit.service.AuditEventQueryService;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

// Read-only query API of the audit log. SecurityConfiguration restricts it to AUDITOR and ADMIN (ADR-37).
@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private static final String DEFAULT_PAGE = "" + PageParameters.DEFAULT_PAGE;
    private static final String DEFAULT_SIZE = "" + PageParameters.DEFAULT_SIZE;

    private final AuditEventQueryService auditEventQueryService;

    public AuditController(AuditEventQueryService auditEventQueryService) {
        this.auditEventQueryService = auditEventQueryService;
    }

    // from and to require an offset (e.g. Z), so the range never depends on the server's time zone.
    @GetMapping("/events")
    public ResponseEntity<Page<AuditEventResponse>> findEvents(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) UUID incidentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(defaultValue = DEFAULT_PAGE) int page,
            @RequestParam(defaultValue = DEFAULT_SIZE) int size) {
        AuditEventFilter filter = new AuditEventFilter(blankToNull(type), actorId, blankToNull(role), incidentId,
                toInstant(from), toInstant(to));
        return noStore(auditEventQueryService.findEvents(filter, page, size));
    }

    @GetMapping("/incidents/{incidentId}/history")
    public ResponseEntity<Page<AuditEventResponse>> findIncidentHistory(
            @PathVariable UUID incidentId,
            @RequestParam(defaultValue = DEFAULT_PAGE) int page,
            @RequestParam(defaultValue = DEFAULT_SIZE) int size) {
        return noStore(auditEventQueryService.findIncidentHistory(incidentId, page, size));
    }

    // Audit data must not be kept by browsers or proxies.
    private static ResponseEntity<Page<AuditEventResponse>> noStore(Page<AuditEventResponse> events) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(events);
    }

    // An empty parameter (?type=) does not filter, as already happens with the UUIDs and dates.
    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value : null;
    }

    private static Instant toInstant(OffsetDateTime dateTime) {
        return dateTime == null ? null : dateTime.toInstant();
    }
}
