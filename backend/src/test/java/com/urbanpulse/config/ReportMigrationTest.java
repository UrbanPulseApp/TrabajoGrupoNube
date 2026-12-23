package com.urbanpulse.config;

import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration of the incidents that existed before the citizen reports (issue #116, D-F3-05):
 * each one gets its own report, without author and without grouping.
 * It runs in its own schema, so it can start from V1 with data without touching the test schema.
 */
@SpringBootTest
@ActiveProfiles("test")
class ReportMigrationTest {

    private static final String SCHEMA = "urbanpulse_migration_test";
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 11, 3, 9, 30);

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void migrateToTheSchemaPreviousToReports() {
        flywayUpTo("1").clean();
        flywayUpTo("1").migrate();
    }

    @AfterEach
    void dropSchema() {
        flywayUpTo("latest").clean();
    }

    @Test
    void shouldCreateOneAuthorlessReportWithTheDataOfEachExistingIncident() {
        UUID streetId = insertLegacyIncident("Bache profundo", "STREET", "REPORTED", CREATED_AT);
        UUID closedId = insertLegacyIncident("Farola apagada", null, "CLOSED", CREATED_AT.plusDays(1));

        flywayUpTo("latest").migrate();

        assertThat(countReports()).isEqualTo(2);
        Map<String, Object> report = findOnlyReportOf(streetId);
        assertThat(report)
                .containsEntry("reporter_id", null)
                .containsEntry("description", "Descripción de Bache profundo")
                .containsEntry("category", "STREET")
                .containsEntry("latitude", 36.7201)
                .containsEntry("longitude", -4.4214)
                .containsEntry("link_type", "ORIGINAL");
        assertThat(report.get("created_at")).isEqualTo(java.sql.Timestamp.valueOf(CREATED_AT));
        assertThat(findOnlyReportOf(closedId)).containsEntry("category", null);
    }

    @Test
    void shouldInitializeTheReportCounterAndTheLastReportDateOfEachExistingIncident() {
        UUID incidentId = insertLegacyIncident("Bache profundo", "STREET", "VALIDATED", CREATED_AT);

        flywayUpTo("latest").migrate();

        Map<String, Object> incident = jdbcTemplate.queryForMap(
                "SELECT report_count, last_reported_at, status FROM " + SCHEMA + ".incidents WHERE id = ?", incidentId);
        assertThat(incident)
                .containsEntry("report_count", 1)
                .containsEntry("last_reported_at", java.sql.Timestamp.valueOf(CREATED_AT))
                .containsEntry("status", "VALIDATED");
    }

    @Test
    void shouldLinkExistingAttachmentsToTheOnlyReportOfTheirIncident() {
        UUID incidentId = insertLegacyIncident("Bache profundo", "STREET", "REPORTED", CREATED_AT);
        UUID attachmentId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + SCHEMA + ".attachments "
                        + "(id, incident_id, filename, content_type, size, storage_location, created_at) "
                        + "VALUES (?, ?, 'informe.pdf', 'application/pdf', 10, 'informe', ?)",
                attachmentId, incidentId, CREATED_AT);

        flywayUpTo("latest").migrate();

        Object reportId = jdbcTemplate.queryForMap(
                "SELECT report_id FROM " + SCHEMA + ".attachments WHERE id = ?", attachmentId).get("report_id");
        assertThat(reportId).isEqualTo(findOnlyReportOf(incidentId).get("id"));
    }

    @Test
    void shouldNotDuplicateReportsWhenTheMigrationRunsAgain() throws Exception {
        UUID incidentId = insertLegacyIncident("Bache profundo", "STREET", "REPORTED", CREATED_AT);
        flywayUpTo("latest").migrate();
        Object reportId = findOnlyReportOf(incidentId).get("id");

        try (Connection connection = dataSource.getConnection()) {
            String previousSchema = connection.getSchema();
            connection.setSchema(SCHEMA);
            try {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V2__create_reports.sql"));
            } finally {
                connection.setSchema(previousSchema);
            }
        }

        assertThat(findOnlyReportOf(incidentId)).containsEntry("id", reportId);
    }

    private Flyway flywayUpTo(String version) {
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .defaultSchema(SCHEMA)
                .target(version)
                .load();
    }

    private UUID insertLegacyIncident(String title, String category, String status, LocalDateTime createdAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + SCHEMA + ".incidents "
                        + "(id, title, description, category, latitude, longitude, status, created_at) "
                        + "VALUES (?, ?, ?, ?, 36.7201, -4.4214, ?, ?)",
                id, title, "Descripción de " + title, category, status, createdAt);
        return id;
    }

    private int countReports() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + SCHEMA + ".reports", Integer.class);
    }

    private Map<String, Object> findOnlyReportOf(UUID incidentId) {
        List<Map<String, Object>> reports = jdbcTemplate.queryForList(
                "SELECT * FROM " + SCHEMA + ".reports WHERE incident_id = ?", incidentId);
        assertThat(reports).hasSize(1);
        return reports.get(0);
    }
}
