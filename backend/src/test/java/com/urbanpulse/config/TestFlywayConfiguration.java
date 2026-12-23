package com.urbanpulse.config;

import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Rebuilds the isolated test schema from the migrations on every Spring context start (ADR-14, ADR-19).
 * Cleaning is restricted to {@code spring.flyway.schemas=urbanpulse_test}, so the development data in
 * {@code public} is never touched.
 */
@Configuration
@Profile("test")
public class TestFlywayConfiguration {

    @Bean
    public FlywayMigrationStrategy cleanMigrateStrategy() {
        return flyway -> {
            flyway.clean();
            flyway.migrate();
        };
    }
}
