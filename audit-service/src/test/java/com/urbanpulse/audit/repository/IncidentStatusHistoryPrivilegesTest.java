package com.urbanpulse.audit.repository;

import com.urbanpulse.audit.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Verifies at database level that the service role can maintain and rebuild the
// incident_status_history projection, while audit_events stays insert-only (ADR-36).
// The application's JdbcTemplate connects as audit_app, not as the schema owner.
class IncidentStatusHistoryPrivilegesTest extends AbstractIntegrationTest {

    // PostgreSQL SQLSTATE for "insufficient_privilege".
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    private static final Instant ENTERED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID incidentId;

    @BeforeEach
    void setUp() {
        incidentId = UUID.randomUUID();
    }

    @Test
    void connectsAsServiceRole() {
        String user = jdbcTemplate.queryForObject("SELECT current_user", String.class);

        assertThat(user).isEqualTo(APP_DB_USER);
    }

    @Test
    void insertSucceedsAndLeavesTheStatusOpen() {
        insertOpenStatus();

        Map<String, Object> row = findRow();
        assertThat(row.get("id")).isInstanceOf(UUID.class);
        assertThat(row.get("status")).isEqualTo("REPORTED");
        assertThat(row.get("exited_at")).isNull();
        assertThat(row.get("duration_seconds")).isNull();
        assertThat(row.get("exited_event_id")).isNull();
    }

    @Test
    void updateSucceeds() {
        insertOpenStatus();
        UUID exitedEventId = UUID.randomUUID();
        Timestamp exitedAt = Timestamp.from(ENTERED_AT.plusSeconds(90));

        int updated = jdbcTemplate.update(
                "UPDATE incident_status_history SET exited_at = ?, duration_seconds = ?, exited_event_id = ? "
                        + "WHERE incident_id = ?",
                exitedAt, 90L, exitedEventId, incidentId);

        assertThat(updated).isEqualTo(1);
        Map<String, Object> row = findRow();
        assertThat(row.get("exited_at")).isEqualTo(exitedAt);
        assertThat(row.get("duration_seconds")).isEqualTo(90L);
        assertThat(row.get("exited_event_id")).isEqualTo(exitedEventId);
    }

    @Test
    void deleteSucceeds() {
        insertOpenStatus();

        int deleted = jdbcTemplate.update(
                "DELETE FROM incident_status_history WHERE incident_id = ?", incidentId);

        assertThat(deleted).isEqualTo(1);
        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM incident_status_history WHERE incident_id = ?", Integer.class, incidentId);
        assertThat(remaining).isZero();
    }

    // Events may be delivered more than once (ADR-35).
    @Test
    void sameEventCannotOpenTwoRows() {
        UUID enteredEventId = UUID.randomUUID();
        insertOpenStatus(enteredEventId);

        assertThatThrownBy(() -> insertOpenStatus(enteredEventId)).isInstanceOf(DuplicateKeyException.class);
    }

    // The privileges granted on the projection must not leak to the audit log.
    @Test
    void auditEventsStillRejectsUpdate() {
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE audit_events SET event_type = 'TAMPERED'"))
                .isInstanceOf(DataAccessException.class)
                .satisfies(ex -> {
                    SQLException sqlException = (SQLException) ((DataAccessException) ex).getRootCause();
                    assertThat(sqlException.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE);
                });
    }

    private void insertOpenStatus() {
        insertOpenStatus(UUID.randomUUID());
    }

    private void insertOpenStatus(UUID enteredEventId) {
        jdbcTemplate.update(
                "INSERT INTO incident_status_history (incident_id, status, entered_at, entered_event_id) "
                        + "VALUES (?, ?, ?, ?)",
                incidentId, "REPORTED", Timestamp.from(ENTERED_AT), enteredEventId);
    }

    private Map<String, Object> findRow() {
        return jdbcTemplate.queryForMap(
                "SELECT * FROM incident_status_history WHERE incident_id = ?", incidentId);
    }
}
