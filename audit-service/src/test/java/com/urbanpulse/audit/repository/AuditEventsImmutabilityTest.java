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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Verifies at database level that audit_events is insert-only for the service role (ADR-36).
// The application's JdbcTemplate connects as audit_app, not as the schema owner.
class AuditEventsImmutabilityTest extends AbstractIntegrationTest {

    // PostgreSQL SQLSTATE for "insufficient_privilege".
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID eventId;

    @BeforeEach
    void setUp() {
        eventId = UUID.randomUUID();
    }

    @Test
    void connectsAsServiceRole() {
        String user = jdbcTemplate.queryForObject("SELECT current_user", String.class);

        assertThat(user).isEqualTo(APP_DB_USER);
    }

    @Test
    void insertSucceeds() {
        insertEvent(eventId);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_events WHERE event_id = ?", Integer.class, eventId);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void duplicateEventIdIsRejected() {
        insertEvent(eventId);

        assertThatThrownBy(() -> insertEvent(eventId)).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void updateIsDenied() {
        insertEvent(eventId);

        assertPermissionDenied(() -> jdbcTemplate.update(
                "UPDATE audit_events SET event_type = 'TAMPERED' WHERE event_id = ?", eventId));
    }

    @Test
    void deleteIsDenied() {
        insertEvent(eventId);

        assertPermissionDenied(() -> jdbcTemplate.update(
                "DELETE FROM audit_events WHERE event_id = ?", eventId));
    }

    @Test
    void truncateIsDenied() {
        insertEvent(eventId);

        assertPermissionDenied(() -> jdbcTemplate.execute("TRUNCATE audit_events"));
    }

    private void insertEvent(UUID id) {
        jdbcTemplate.update(
                "INSERT INTO audit_events (event_id, event_type, schema_version, incident_id, actor_id, "
                        + "actor_role, occurred_at, correlation_id, payload) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)",
                id, "INCIDENT_STATUS_CHANGED", 1, UUID.randomUUID(), UUID.randomUUID(),
                "OPERATOR", Timestamp.from(Instant.now()), UUID.randomUUID().toString(),
                "{\"from\":\"REPORTED\",\"to\":\"IN_PROGRESS\"}");
    }

    // Spring does not map SQLSTATE 42501 to a dedicated exception, so the check is
    // made on the underlying SQLException.
    private void assertPermissionDenied(Runnable statement) {
        assertThatThrownBy(statement::run)
                .isInstanceOf(DataAccessException.class)
                .satisfies(ex -> {
                    SQLException sqlException = (SQLException) ((DataAccessException) ex).getRootCause();
                    assertThat(sqlException.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE);
                    assertThat(sqlException.getMessage()).contains("permission denied");
                });
    }
}
