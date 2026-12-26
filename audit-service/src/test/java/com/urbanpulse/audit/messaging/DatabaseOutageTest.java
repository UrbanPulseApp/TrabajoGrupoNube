package com.urbanpulse.audit.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// A database outage never loses an event (ADR-22, ADR-35): the message goes back to the queue, not
// to the dead letter queue, and it is stored when the database returns.
// It has its own containers instead of extending AbstractIntegrationTest, because pausing the
// shared PostgreSQL would break other tests. @Testcontainers goes first so that the context is
// closed before the containers are stopped.
@Testcontainers
@SpringBootTest(properties = {
        "urbanpulse.security.tokens.public-key=",
        // Fail fast while the database is down (30 s by default)
        "spring.datasource.hikari.connection-timeout=2000",
        // Shows which component takes the readiness down
        "management.endpoint.health.show-details=always",
        // Started by the test, once the deliveries are being observed
        "spring.rabbitmq.listener.simple.auto-startup=false"})
@AutoConfigureMockMvc
@DirtiesContext
class DatabaseOutageTest {

    private static final String INCIDENT_EXCHANGE = "urbanpulse.incident-events";
    private static final String INCIDENT_DLQ = "audit.incident-events.dlq";
    private static final String READINESS_URL = "/actuator/health/readiness";
    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    // Same images and roles as AbstractIntegrationTest.
    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("urbanpulse_audit")
                    .withInitScript("db/init-audit-roles.sql");

    @Container
    private static final RabbitMQContainer RABBIT =
            new RabbitMQContainer(DockerImageName.parse("rabbitmq:4-management"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitListenerEndpointRegistry listenerRegistry;

    @Autowired
    private HikariDataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "audit_app");
        registry.add("spring.datasource.password", () -> "audit_app_test");
        registry.add("spring.flyway.user", () -> "audit_owner");
        registry.add("spring.flyway.password", () -> "audit_owner_test");

        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }

    @Test
    void eventPublishedDuringAnOutageIsStoredWhenTheDatabaseReturns() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        AtomicInteger redeliveries = countRedeliveries();
        listenerRegistry.start();
        mockMvc.perform(get(READINESS_URL)).andExpect(status().isOk());
        awaitIdlePool();

        pausePostgres();
        try {
            publishIncidentReported(eventId, incidentId);

            await().atMost(TIMEOUT).untilAsserted(() -> mockMvc.perform(get(READINESS_URL))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value("DOWN"))
                    .andExpect(jsonPath("$.components.db.status").value("DOWN"))
                    .andExpect(jsonPath("$.components.rabbit.status").value("UP")));
            // The broker only delivers again a message that was not acknowledged, so this proves that
            // the consumer used up its retries and returned the event to the queue.
            await().atMost(TIMEOUT).untilAsserted(() -> assertThat(redeliveries.get()).isPositive());
            assertDeadLetterQueueIsEmpty();
        } finally {
            unpausePostgres();
        }

        // The first queries may still fail while the pool replaces its broken connections.
        await().atMost(TIMEOUT).ignoreExceptions().untilAsserted(() -> {
            assertThat(countAuditEvents(eventId)).isEqualTo(1);
            assertThat(countReportedPeriods(incidentId, eventId)).isEqualTo(1);
            mockMvc.perform(get(READINESS_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"));
        });
        assertDeadLetterQueueIsEmpty();
    }

    // Counts the messages that the broker delivers again. The in-memory retries are not counted.
    private AtomicInteger countRedeliveries() {
        AtomicInteger redeliveries = new AtomicInteger();
        listenerRegistry.getListenerContainers().forEach(container ->
                ((AbstractMessageListenerContainer) container).addAfterReceivePostProcessors(message -> {
                    if (Boolean.TRUE.equals(message.getMessageProperties().isRedelivered())) {
                        redeliveries.incrementAndGet();
                    }
                    return message;
                }));
        return redeliveries;
    }

    // Hikari does not validate a connection used in the last 500 ms. Pausing the database just then
    // would leave a query waiting for an answer, instead of failing, until the database returns.
    private void awaitIdlePool() {
        await().during(Duration.ofSeconds(1)).atMost(TIMEOUT).until(() ->
                dataSource.getHikariPoolMXBean().getIdleConnections() == dataSource.getMaximumPoolSize());
    }

    // Pausing keeps the mapped port, which would change if the container were restarted.
    private void pausePostgres() {
        DockerClientFactory.instance().client().pauseContainerCmd(POSTGRES.getContainerId()).exec();
    }

    private void unpausePostgres() {
        DockerClientFactory.instance().client().unpauseContainerCmd(POSTGRES.getContainerId()).exec();
    }

    private void publishIncidentReported(UUID eventId, UUID incidentId) throws IOException {
        try (InputStream json = new ClassPathResource("contracts/incident-reported-v1.json").getInputStream()) {
            ObjectNode event = (ObjectNode) objectMapper.readTree(json);
            event.put("eventId", eventId.toString());
            event.put("incidentId", incidentId.toString());
            Message message = MessageBuilder.withBody(objectMapper.writeValueAsBytes(event))
                    .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                    .build();
            rabbitTemplate.send(INCIDENT_EXCHANGE, "IncidentReported", message);
        }
    }

    private void assertDeadLetterQueueIsEmpty() {
        assertThat(rabbitTemplate.receive(INCIDENT_DLQ)).as("message in %s", INCIDENT_DLQ).isNull();
    }

    private int countAuditEvents(UUID eventId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_events WHERE event_id = ?", Integer.class, eventId);
    }

    private int countReportedPeriods(UUID incidentId, UUID eventId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM incident_status_history "
                        + "WHERE incident_id = ? AND entered_event_id = ? AND status = 'REPORTED'",
                Integer.class, incidentId, eventId);
    }
}
