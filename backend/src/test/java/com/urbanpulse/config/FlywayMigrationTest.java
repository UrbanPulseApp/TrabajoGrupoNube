package com.urbanpulse.config;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Versioned migrations of the monolith (issue #110, ADR-19).
 * The context only starts if Hibernate validates the entities against the schema built by Flyway
 * (ddl-auto=validate), so a successful start already proves both are in sync.
 */
@SpringBootTest
@ActiveProfiles("test")
class FlywayMigrationTest {

    private static final List<String> BASELINE_TABLES = Arrays.asList(
            "assignments", "attachment_upload_reservations", "attachments", "external_observations",
            "incidents", "notifications", "status_changes", "urban_assets", "urban_contexts", "users");

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldApplyEveryMigrationSuccessfullyInTheIsolatedTestSchema() {
        MigrationInfo[] applied = flyway.info().applied();
        // When Flyway creates the schema itself (e.g. on a fresh CI database) it records an
        // unversioned "<< Flyway Schema Creation >>" marker first, so only versioned rows are checked.
        List<MigrationInfo> versioned = Arrays.stream(applied)
                .filter(migration -> migration.getVersion() != null)
                .collect(Collectors.toList());

        assertThat(flyway.getConfiguration().getSchemas()).containsExactly("urbanpulse_test");
        assertThat(versioned).isNotEmpty();
        assertThat(versioned.get(0).getVersion().getVersion()).isEqualTo("1");
        assertThat(applied).allMatch(migration -> migration.getState() == MigrationState.SUCCESS);
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void shouldCreateTheBaselineTablesFromScratch() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables "
                        + "WHERE table_schema = 'urbanpulse_test' AND table_type = 'BASE TABLE'",
                String.class);

        assertThat(tables).containsAll(BASELINE_TABLES).contains("flyway_schema_history");
    }
}
