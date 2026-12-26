package com.urbanpulse.audit.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

// End-to-end consumption with a real broker and database: contract JSON -> queue -> audit_events.
// audit_app cannot delete rows, so each test uses a random eventId and searches by it.
class AuditEventConsumerTest extends AbstractIntegrationTest {

    private static final String INCIDENT_EXCHANGE = "urbanpulse.incident-events";
    private static final String USER_EXCHANGE = "urbanpulse.user-events";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitListenerEndpointRegistry listenerRegistry;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void startListeners() {
        listenerRegistry.start();
    }

    @AfterEach
    void stopListeners() {
        listenerRegistry.stop();
    }

    @Test
    void storesIncidentReportedWithItsColumns() throws IOException {
        UUID eventId = UUID.randomUUID();
        ObjectNode event = contract("incident-reported-v1.json", eventId);

        publish(INCIDENT_EXCHANGE, event);

        awaitStored(eventId);
        Map<String, Object> row = findRow(eventId);
        assertThat(row.get("event_type")).isEqualTo("IncidentReported");
        assertThat(row.get("schema_version")).isEqualTo(1);
        assertThat(row.get("incident_id")).isEqualTo(UUID.fromString("a3d5c7e9-1f2b-4a6c-8e0d-5b7f9a1c3e10"));
        assertThat(row.get("actor_id")).isEqualTo(UUID.fromString("c1b2a394-8576-4d3e-9f10-2a4b6c8d0e21"));
        assertThat(row.get("actor_role")).isEqualTo("CITIZEN");
        assertThat(row.get("occurred_at")).isEqualTo(Timestamp.from(Instant.parse("2026-12-01T09:30:00Z")));
        assertThat(row.get("received_at")).isNotNull();
        assertThat(row.get("correlation_id")).isEqualTo("2f9d4b6a-7c81-4e35-b0a9-6d1e3f5a7c30");
        assertThat(objectMapper.readTree((String) row.get("payload_text"))).isEqualTo(event.get("payload"));
    }

    @Test
    void storesTheSameMessageOnlyOnce() throws IOException {
        UUID eventId = UUID.randomUUID();
        UUID lastEventId = UUID.randomUUID();
        ObjectNode event = contract("incident-reported-v1.json", eventId);

        publish(INCIDENT_EXCHANGE, event);
        publish(INCIDENT_EXCHANGE, event);
        // The queue has a single consumer and keeps the order: once this event is stored, both
        // deliveries of the previous one have already been processed.
        publish(INCIDENT_EXCHANGE, contract("incident-reported-v1.json", lastEventId));

        awaitStored(lastEventId);
        assertThat(countRows(eventId)).isEqualTo(1);
    }

    @Test
    void storesUserAccountCreatedWithoutIncident() throws IOException {
        UUID eventId = UUID.randomUUID();
        ObjectNode event = contract("user-account-created-v1.json", eventId);

        publish(USER_EXCHANGE, event);

        awaitStored(eventId);
        Map<String, Object> row = findRow(eventId);
        assertThat(row.get("event_type")).isEqualTo("UserAccountCreated");
        assertThat(row.get("incident_id")).isNull();
        assertThat(row.get("actor_role")).isEqualTo("ADMIN");
        assertThat(objectMapper.readTree((String) row.get("payload_text"))).isEqualTo(event.get("payload"));
    }

    private ObjectNode contract(String file, UUID eventId) throws IOException {
        try (InputStream json = new ClassPathResource("contracts/" + file).getInputStream()) {
            ObjectNode event = (ObjectNode) objectMapper.readTree(json);
            event.put("eventId", eventId.toString());
            return event;
        }
    }

    private void publish(String exchange, ObjectNode event) throws IOException {
        Message message = MessageBuilder.withBody(objectMapper.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .build();
        rabbitTemplate.send(exchange, event.get("eventType").asText(), message);
    }

    private void awaitStored(UUID eventId) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(countRows(eventId)).isEqualTo(1));
    }

    private int countRows(UUID eventId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_events WHERE event_id = ?", Integer.class, eventId);
    }

    private Map<String, Object> findRow(UUID eventId) {
        return jdbcTemplate.queryForMap(
                "SELECT *, payload::text AS payload_text FROM audit_events WHERE event_id = ?", eventId);
    }
}
