package com.urbanpulse.audit.service;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.urbanpulse.audit.domain.AuditEventEnvelope;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AuditEventIngestionServiceTest extends AbstractIntegrationTest {

    @Autowired
    private AuditEventIngestionService ingestionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void reportsStoredFirstAndDuplicateAfterwards() {
        AuditEventEnvelope event = eventWithoutOptionalFields();

        assertThat(ingestionService.ingest(event)).isEqualTo(IngestionResult.STORED);
        assertThat(ingestionService.ingest(event)).isEqualTo(IngestionResult.DUPLICATE);
    }

    @Test
    void storesEventWithoutActorIncidentOrCorrelationId() {
        AuditEventEnvelope event = eventWithoutOptionalFields();

        ingestionService.ingest(event);

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT * FROM audit_events WHERE event_id = ?", event.getEventId());
        assertThat(row.get("incident_id")).isNull();
        assertThat(row.get("actor_id")).isNull();
        assertThat(row.get("actor_role")).isNull();
        assertThat(row.get("correlation_id")).isNull();
    }

    private AuditEventEnvelope eventWithoutOptionalFields() {
        AuditEventEnvelope event = new AuditEventEnvelope();
        event.setEventId(UUID.randomUUID());
        event.setEventType("UserRoleChanged");
        event.setSchemaVersion(1);
        event.setOccurredAt(Instant.parse("2026-12-01T12:00:00Z"));
        event.setPayload(JsonNodeFactory.instance.objectNode());
        return event;
    }
}
