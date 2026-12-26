package com.urbanpulse.audit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.urbanpulse.audit.domain.AuditEventEnvelope;
import com.urbanpulse.audit.domain.AuditEventTypes;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

// Verifies that rebuildAll() repairs a corrupted projection (ADR-36). The database is shared with
// other test classes, so the assertions only look at the incidents of each test.
class IncidentStatusProjectionRebuildTest extends AbstractIntegrationTest {

    private static final Instant START = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private AuditEventIngestionService ingestionService;

    @Autowired
    private IncidentStatusProjectionService projectionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID firstIncident;
    private UUID secondIncident;

    @BeforeEach
    void storeEvents() {
        firstIncident = UUID.randomUUID();
        ingest(firstIncident, AuditEventTypes.INCIDENT_REPORTED, "status", "REPORTED", 0);
        ingest(firstIncident, AuditEventTypes.INCIDENT_STATUS_CHANGED, "newStatus", "VALIDATED", 60);
        ingest(firstIncident, AuditEventTypes.INCIDENT_STATUS_CHANGED, "newStatus", "ASSIGNED", 360);

        secondIncident = UUID.randomUUID();
        ingest(secondIncident, AuditEventTypes.INCIDENT_REPORTED, "status", "REPORTED", 0);
        ingest(secondIncident, AuditEventTypes.INCIDENT_STATUS_CHANGED, "newStatus", "REJECTED", 30);
    }

    @Test
    void repairsDeletedAlteredAndSpuriousRows() {
        List<Map<String, Object>> firstHistory = findHistory(firstIncident);
        List<Map<String, Object>> secondHistory = findHistory(secondIncident);
        assertThat(firstHistory).hasSize(3);
        assertThat(secondHistory).hasSize(2);

        UUID unknownIncident = UUID.randomUUID();
        jdbcTemplate.update("DELETE FROM incident_status_history WHERE incident_id = ? AND status = 'VALIDATED'",
                firstIncident);
        jdbcTemplate.update("UPDATE incident_status_history SET status = 'CLOSED', duration_seconds = 999 "
                + "WHERE incident_id = ?", secondIncident);
        jdbcTemplate.update("INSERT INTO incident_status_history (incident_id, status, entered_at, entered_event_id) "
                + "VALUES (?, 'REPORTED', now(), ?)", unknownIncident, UUID.randomUUID());

        int processed = projectionService.rebuildAll();

        assertThat(processed).isEqualTo(jdbcTemplate.queryForObject(
                "SELECT count(DISTINCT incident_id) FROM audit_events", Integer.class));
        assertThat(findHistory(firstIncident)).isEqualTo(firstHistory);
        assertThat(findHistory(secondIncident)).isEqualTo(secondHistory);
        assertThat(findHistory(unknownIncident)).isEmpty();
    }

    // The service may be consuming in another process while the projection is rebuilt.
    @Test
    void waitsForAnIngestionInProgressAndIncludesItsEvent() throws Exception {
        CompletableFuture<Integer> rebuild = new TransactionTemplate(transactionManager).execute(status -> {
            ingest(firstIncident, AuditEventTypes.INCIDENT_STATUS_CHANGED, "newStatus", "IN_PROGRESS", 400);
            CompletableFuture<Integer> future = CompletableFuture.supplyAsync(projectionService::rebuildAll);
            assertThat(future).as("blocked until the ingestion commits")
                    .failsWithin(500, TimeUnit.MILLISECONDS);
            return future;
        });

        rebuild.get(10, TimeUnit.SECONDS);

        assertThat(findHistory(firstIncident)).extracting(row -> row.get("status"))
                .containsExactly("REPORTED", "VALIDATED", "ASSIGNED", "IN_PROGRESS");
    }

    private void ingest(UUID incidentId, String eventType, String statusField, String status, long second) {
        ObjectNode payload = objectMapper.createObjectNode().put(statusField, status);
        AuditEventEnvelope event = new AuditEventEnvelope();
        event.setEventId(UUID.randomUUID());
        event.setEventType(eventType);
        event.setSchemaVersion(1);
        event.setOccurredAt(START.plusSeconds(second));
        event.setIncidentId(incidentId);
        event.setPayload(payload);
        ingestionService.ingest(event);
    }

    // Every column except id, which is generated again on each rebuild.
    private List<Map<String, Object>> findHistory(UUID incidentId) {
        return jdbcTemplate.queryForList(
                "SELECT incident_id, status, entered_at, exited_at, duration_seconds, entered_event_id, "
                        + "exited_event_id FROM incident_status_history WHERE incident_id = ? ORDER BY entered_at",
                incidentId);
    }
}
