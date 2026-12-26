package com.urbanpulse.context.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

// Isolated PostgreSQL 16 container, shared by every test class of the JVM (ADR-14).
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractIntegrationTest {

    // The same script that Docker Compose uses, so the tests also cover the roles.
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("urbanpulse_context")
            .withEnv("SERVICE_DB_OWNER", "context_owner")
            .withEnv("SERVICE_DB_OWNER_PASSWORD", "context_owner_test")
            .withEnv("SERVICE_DB_APP", "context_app")
            .withEnv("SERVICE_DB_APP_PASSWORD", "context_app_test")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../docker/postgres/init-service-roles.sh", 0755),
                    "/docker-entrypoint-initdb.d/init-service-roles.sh");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void registerDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "context_app");
        registry.add("spring.datasource.password", () -> "context_app_test");
        registry.add("spring.flyway.user", () -> "context_owner");
        registry.add("spring.flyway.password", () -> "context_owner_test");
    }
}
