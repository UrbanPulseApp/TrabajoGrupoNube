package com.urbanpulse.audit.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.api.dto.AuditEventResponse;
import com.urbanpulse.audit.domain.AuditEventFilter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Read side of the insert-only audit_events table (ADR-36); AuditEventWriter is the write side.
// Plain SQL instead of a JPA entity: there is no managed object that Hibernate could try to update,
// and the jsonb payload needs no custom type.
@Repository
public class AuditEventReader {

    private static final String SELECT_EVENTS =
            "SELECT event_id, event_type, schema_version, incident_id, actor_id, actor_role, "
                    + "occurred_at, received_at, correlation_id, payload FROM audit_events";

    private static final String COUNT_EVENTS = "SELECT count(*) FROM audit_events";

    // Fixed order: newest first, with the primary key as tie-breaker so that pages never repeat or
    // skip events (ADR-20).
    private static final String ORDER_AND_PAGE =
            " ORDER BY occurred_at DESC, event_id LIMIT :limit OFFSET :offset";

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AuditEventReader(NamedParameterJdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    // The order is always the one above; the sort of the pageable is only echoed in the page.
    public Page<AuditEventResponse> find(AuditEventFilter filter, Pageable pageable) {
        MapSqlParameterSource parameters = new MapSqlParameterSource();
        String where = where(filter, parameters);
        parameters.addValue("limit", pageable.getPageSize());
        parameters.addValue("offset", pageable.getOffset());

        List<AuditEventResponse> events = jdbcTemplate.query(
                SELECT_EVENTS + where + ORDER_AND_PAGE, parameters, (row, rowNumber) -> toResponse(row));

        return PageableExecutionUtils.getPage(events, pageable,
                () -> jdbcTemplate.queryForObject(COUNT_EVENTS + where, parameters, Long.class));
    }

    // Only fixed fragments are concatenated; the values always travel as bound parameters.
    private static String where(AuditEventFilter filter, MapSqlParameterSource parameters) {
        List<String> conditions = new ArrayList<>();
        if (filter.getEventType() != null) {
            conditions.add("event_type = :eventType");
            parameters.addValue("eventType", filter.getEventType(), Types.VARCHAR);
        }
        if (filter.getActorId() != null) {
            conditions.add("actor_id = :actorId");
            parameters.addValue("actorId", filter.getActorId(), Types.OTHER);
        }
        if (filter.getActorRole() != null) {
            conditions.add("actor_role = :actorRole");
            parameters.addValue("actorRole", filter.getActorRole(), Types.VARCHAR);
        }
        if (filter.getIncidentId() != null) {
            conditions.add("incident_id = :incidentId");
            parameters.addValue("incidentId", filter.getIncidentId(), Types.OTHER);
        }
        if (filter.getFrom() != null) {
            conditions.add("occurred_at >= :from");
            parameters.addValue("from", toUtc(filter.getFrom()), Types.TIMESTAMP_WITH_TIMEZONE);
        }
        if (filter.getTo() != null) {
            conditions.add("occurred_at <= :to");
            parameters.addValue("to", toUtc(filter.getTo()), Types.TIMESTAMP_WITH_TIMEZONE);
        }
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }

    private AuditEventResponse toResponse(ResultSet row) throws SQLException {
        return new AuditEventResponse(
                row.getObject("event_id", UUID.class),
                row.getString("event_type"),
                row.getInt("schema_version"),
                row.getObject("incident_id", UUID.class),
                row.getObject("actor_id", UUID.class),
                row.getString("actor_role"),
                row.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                row.getObject("received_at", OffsetDateTime.class).toInstant(),
                row.getString("correlation_id"),
                parse(row.getString("payload")));
    }

    private JsonNode parse(String payload) {
        try {
            return objectMapper.readTree(payload);
        } catch (JsonProcessingException ex) {
            // Not expected: the column is jsonb, so PostgreSQL only stores valid JSON.
            throw new IllegalStateException("Stored payload is not valid JSON", ex);
        }
    }

    private static OffsetDateTime toUtc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
