package com.urbanpulse.audit.repository;

import com.urbanpulse.audit.domain.AuditEventEnvelope;
import com.urbanpulse.audit.domain.EventActor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.ZoneOffset;

// Appends events to the insert-only audit_events table (ADR-36). Plain SQL instead of JPA because
// ON CONFLICT DO NOTHING discards duplicates atomically, without a previous SELECT.
@Repository
public class AuditEventWriter {

    // received_at is left to the database default.
    private static final String INSERT_EVENT =
            "INSERT INTO audit_events (event_id, event_type, schema_version, incident_id, actor_id, "
                    + "actor_role, occurred_at, correlation_id, payload) "
                    + "VALUES (:eventId, :eventType, :schemaVersion, :incidentId, :actorId, "
                    + ":actorRole, :occurredAt, :correlationId, CAST(:payload AS jsonb)) "
                    + "ON CONFLICT (event_id) DO NOTHING";

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public AuditEventWriter(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // Returns the number of inserted rows: 0 means the event was already stored.
    public int insert(AuditEventEnvelope event) {
        EventActor actor = event.getActor();

        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("eventId", event.getEventId(), Types.OTHER)
                .addValue("eventType", event.getEventType(), Types.VARCHAR)
                .addValue("schemaVersion", event.getSchemaVersion(), Types.INTEGER)
                .addValue("incidentId", event.getIncidentId(), Types.OTHER)
                .addValue("actorId", actor == null ? null : actor.getActorId(), Types.OTHER)
                .addValue("actorRole", actor == null ? null : actor.getRole(), Types.VARCHAR)
                .addValue("occurredAt", event.getOccurredAt() == null
                        ? null : event.getOccurredAt().atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("correlationId", event.getCorrelationId(), Types.VARCHAR)
                .addValue("payload", event.getPayload() == null
                        ? null : event.getPayload().toString(), Types.VARCHAR);

        return jdbcTemplate.update(INSERT_EVENT, parameters);
    }
}
