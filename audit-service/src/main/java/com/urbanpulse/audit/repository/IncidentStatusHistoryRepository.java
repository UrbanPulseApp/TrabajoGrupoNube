package com.urbanpulse.audit.repository;

import com.urbanpulse.audit.domain.AuditEventTypes;
import com.urbanpulse.audit.domain.IncidentStatusEvent;
import com.urbanpulse.audit.domain.IncidentStatusPeriod;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// Reads the status events of an incident from audit_events and writes the
// incident_status_history projection derived from them (ADR-36).
@Repository
public class IncidentStatusHistoryRepository {

    // IncidentReported always opens REPORTED; the other type carries the new status in its payload.
    private static final String SELECT_STATUS_EVENTS =
            "SELECT event_id, occurred_at, "
                    + "CASE WHEN event_type = :reportedType THEN 'REPORTED' ELSE payload ->> 'newStatus' END AS status "
                    + "FROM audit_events "
                    + "WHERE incident_id = :incidentId AND event_type IN (:reportedType, :statusChangedType) "
                    + "ORDER BY occurred_at, event_id";

    private static final String DELETE_HISTORY =
            "DELETE FROM incident_status_history WHERE incident_id = :incidentId";

    // Blocks other writers until the transaction ends; readers keep seeing the previous rows.
    private static final String LOCK_HISTORY =
            "LOCK TABLE incident_status_history IN SHARE ROW EXCLUSIVE MODE";

    // DELETE instead of TRUNCATE, which audit_app is not allowed to run.
    private static final String DELETE_ALL_HISTORY = "DELETE FROM incident_status_history";

    private static final String SELECT_INCIDENT_IDS =
            "SELECT DISTINCT incident_id FROM audit_events WHERE incident_id IS NOT NULL";

    private static final String INSERT_PERIOD =
            "INSERT INTO incident_status_history (incident_id, status, entered_at, exited_at, "
                    + "duration_seconds, entered_event_id, exited_event_id) "
                    + "VALUES (:incidentId, :status, :enteredAt, :exitedAt, "
                    + ":durationSeconds, :enteredEventId, :exitedEventId)";

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public IncidentStatusHistoryRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<IncidentStatusEvent> findStatusEvents(UUID incidentId) {
        SqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("incidentId", incidentId)
                .addValue("reportedType", AuditEventTypes.INCIDENT_REPORTED)
                .addValue("statusChangedType", AuditEventTypes.INCIDENT_STATUS_CHANGED);

        return jdbcTemplate.query(SELECT_STATUS_EVENTS, parameters, (row, rowNumber) -> new IncidentStatusEvent(
                row.getObject("event_id", UUID.class),
                row.getString("status"),
                row.getObject("occurred_at", OffsetDateTime.class).toInstant()));
    }

    public void deleteByIncidentId(UUID incidentId) {
        jdbcTemplate.update(DELETE_HISTORY, new MapSqlParameterSource("incidentId", incidentId));
    }

    public void lockForRebuild() {
        jdbcTemplate.getJdbcOperations().execute(LOCK_HISTORY);
    }

    public void deleteAll() {
        jdbcTemplate.getJdbcOperations().update(DELETE_ALL_HISTORY);
    }

    public List<UUID> findIncidentIds() {
        return jdbcTemplate.getJdbcOperations().queryForList(SELECT_INCIDENT_IDS, UUID.class);
    }

    public void insertAll(List<IncidentStatusPeriod> periods) {
        jdbcTemplate.batchUpdate(INSERT_PERIOD,
                periods.stream().map(this::toParameters).toArray(SqlParameterSource[]::new));
    }

    private SqlParameterSource toParameters(IncidentStatusPeriod period) {
        return new MapSqlParameterSource()
                .addValue("incidentId", period.getIncidentId(), Types.OTHER)
                .addValue("status", period.getStatus(), Types.VARCHAR)
                .addValue("enteredAt", toUtc(period.getEnteredAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("exitedAt", toUtc(period.getExitedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("durationSeconds", period.getDurationSeconds(), Types.BIGINT)
                .addValue("enteredEventId", period.getEnteredEventId(), Types.OTHER)
                .addValue("exitedEventId", period.getExitedEventId(), Types.OTHER);
    }

    private static OffsetDateTime toUtc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
