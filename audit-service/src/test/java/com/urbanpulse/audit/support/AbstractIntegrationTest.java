package com.urbanpulse.audit.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

// Base class for integration tests: real PostgreSQL 16 and RabbitMQ 4 containers.
// Singleton container pattern: the containers are started once per JVM in the static
// initializer and shared by every test class (Testcontainers' Ryuk removes them at exit).
// @Testcontainers/@Container are deliberately not used, because they would stop the
// containers after each test class.
// The token key is blank by default, so a developer's own .env never affects the tests. Those that
// need tokens register TestTokenKeys.MONOLITH with @DynamicPropertySource.
@SpringBootTest(properties = "urbanpulse.security.tokens.public-key=")
public abstract class AbstractIntegrationTest {

    // Must match the passwords in src/test/resources/db/init-audit-roles.sql.
    protected static final String APP_DB_USER = "audit_app";
    protected static final String APP_DB_PASSWORD = "audit_app_test";
    protected static final String OWNER_DB_USER = "audit_owner";
    protected static final String OWNER_DB_PASSWORD = "audit_owner_test";

    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("urbanpulse_audit")
                    .withInitScript("db/init-audit-roles.sql");

    protected static final RabbitMQContainer RABBIT =
            new RabbitMQContainer(DockerImageName.parse("rabbitmq:4-management"));

    static {
        POSTGRES.start();
        RABBIT.start();
    }

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        // The service connects with its runtime role, never as the container superuser.
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> APP_DB_USER);
        registry.add("spring.datasource.password", () -> APP_DB_PASSWORD);
        // Migrations run as the schema owner, as in every other environment.
        registry.add("spring.flyway.user", () -> OWNER_DB_USER);
        registry.add("spring.flyway.password", () -> OWNER_DB_PASSWORD);

        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        // Every cached context shares this broker, so listeners stay stopped and never steal messages
        // from other tests. Tests that need them start them with RabbitListenerEndpointRegistry.
        registry.add("spring.rabbitmq.listener.simple.auto-startup", () -> false);
    }
}
