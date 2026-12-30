package com.urbanpulse.audit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.urbanpulse.audit.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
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
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

// Verifies incident_status_history after consuming real messages. Each test uses a random
// incident, and the event and its projection are committed together: once the last event is
// visible in audit_events, the projection is up to date.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class IncidentStatusProjectionTest extends AbstractIntegrationTest {

    private static final String INCIDENT_EXCHANGE = "urbanpulse.incident-events";
    private static final String INCIDENT_DLQ = "audit.incident-events.dlq";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Instant START = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitListenerEndpointRegistry listenerRegistry;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private UUID incidentId;

    @BeforeAll
    void startListeners() {
        listenerRegistry.start();
    }

    @AfterAll
    void stopListeners() {
        listenerRegistry.stop();
    }

    @BeforeEach
    void setUp() {
        incidentId = UUID.randomUUID();
    }

    @Test
    void closesEachStatusWithItsDurationAndLeavesTheLastOneOpen() throws IOException {
        ObjectNode reported = reported(0);
        ObjectNode validated = statusChanged("REPORTED", "VALIDATED", 60);
        ObjectNode assigned = statusChanged("VALIDATED", "ASSIGNED", 360);

        publish(reported, validated, assigned);

        awaitStoredEvents(3);
        assertThat(findHistory()).containsExactly(
                row("REPORTED", 0, 60, reported, validated),
                row("VALIDATED", 60, 360, validated, assigned),
                openRow("ASSIGNED", 360, assigned));
    }

    @Test
    void outOfOrderEventsLeaveTheSameRows() throws IOException {
        ObjectNode reported = reported(0);
        ObjectNode validated = statusChanged("REPORTED", "VALIDATED", 60);
        ObjectNode assigned = statusChanged("VALIDATED", "ASSIGNED", 360);

        publish(assigned, reported, validated);

        awaitStoredEvents(3);
        assertThat(findHistory()).containsExactly(
                row("REPORTED", 0, 60, reported, validated),
                row("VALIDATED", 60, 360, validated, assigned),
                openRow("ASSIGNED", 360, assigned));
    }

    @Test
    void duplicatedEventsDoNotDuplicateRows() throws IOException {
        ObjectNode reported = reported(0);
        ObjectNode validated = statusChanged("REPORTED", "VALIDATED", 60);
        ObjectNode assigned = statusChanged("VALIDATED", "ASSIGNED", 360);

        // The last event is new, so when it is stored the duplicates have already been processed.
        publish(reported, validated, reported, validated, assigned);

        awaitStoredEvents(3);
        assertThat(findHistory()).containsExactly(
                row("REPORTED", 0, 60, reported, validated),
                row("VALIDATED", 60, 360, validated, assigned),
                openRow("ASSIGNED", 360, assigned));
    }

    @Test
    void repeatedStatusHasOneRowPerVisit() throws IOException {
        ObjectNode reported = reported(0);
        ObjectNode validated = statusChanged("REPORTED", "VALIDATED", 10);
        ObjectNode assigned = statusChanged("VALIDATED", "ASSIGNED", 20);
        ObjectNode inProgress = statusChanged("ASSIGNED", "IN_PROGRESS", 30);
        ObjectNode resolved = statusChanged("IN_PROGRESS", "RESOLVED", 130);
        ObjectNode reopened = statusChanged("RESOLVED", "REOPENED", 200);
        ObjectNode inProgressAgain = statusChanged("REOPENED", "IN_PROGRESS", 250);

        publish(reported, validated, assigned, inProgress, resolved, reopened, inProgressAgain);

        awaitStoredEvents(7);
        List<String> history = findHistory();
        assertThat(history).hasSize(7);
        assertThat(history).filteredOn(row -> row.startsWith("IN_PROGRESS ")).containsExactly(
                row("IN_PROGRESS", 30, 130, inProgress, resolved),
                openRow("IN_PROGRESS", 250, inProgressAgain));
    }

    // The event and its projection share the transaction: if the projection fails, nothing changes.
    @Test
    void eventThatCannotBeProjectedIsNotStoredAndGoesToTheDeadLetterQueue() throws IOException {
        ObjectNode reported = reported(0);
        ObjectNode withoutNewStatus = statusChanged("REPORTED", "VALIDATED", 60);
        ((ObjectNode) withoutNewStatus.get("payload")).remove("newStatus");

        publish(reported, withoutNewStatus);

        Message deadLetter = rabbitTemplate.receive(INCIDENT_DLQ, TIMEOUT.toMillis());
        assertThat(deadLetter).isNotNull();
        assertThat(objectMapper.readTree(deadLetter.getBody())).isEqualTo(withoutNewStatus);
        assertThat(countStoredEvents()).isEqualTo(1);
        assertThat(findHistory()).containsExactly(openRow("REPORTED", 0, reported));
    }

    private ObjectNode reported(long second) throws IOException {
        return event("incident-reported-v1.json", second);
    }

    private ObjectNode statusChanged(String previousStatus, String newStatus, long second) throws IOException {
        ObjectNode event = event("incident-status-changed-v1.json", second);
        ((ObjectNode) event.get("payload")).put("previousStatus", previousStatus).put("newStatus", newStatus);
        return event;
    }

    private ObjectNode event(String contract, long second) throws IOException {
        try (InputStream json = new ClassPathResource("contracts/" + contract).getInputStream()) {
            ObjectNode event = (ObjectNode) objectMapper.readTree(json);
            return event.put("eventId", UUID.randomUUID().toString())
                    .put("incidentId", incidentId.toString())
                    .put("occurredAt", START.plusSeconds(second).toString());
        }
    }

    private void publish(ObjectNode... events) throws IOException {
        for (ObjectNode event : events) {
            Message message = MessageBuilder.withBody(objectMapper.writeValueAsBytes(event))
                    .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                    .build();
            rabbitTemplate.send(INCIDENT_EXCHANGE, event.get("eventType").asText(), message);
        }
    }

    private void awaitStoredEvents(int expected) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(countStoredEvents()).isEqualTo(expected));
    }

    private int countStoredEvents() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_events WHERE incident_id = ?", Integer.class, incidentId);
    }

    // Rows as text, with times in seconds since START, so a failed assertion is easy to read.
    private List<String> findHistory() {
        return jdbcTemplate.queryForList(
                "SELECT * FROM incident_status_history WHERE incident_id = ? ORDER BY entered_at", incidentId)
                .stream()
                .map(row -> describe(row.get("status"), secondsSinceStart(row.get("entered_at")),
                        secondsSinceStart(row.get("exited_at")), row.get("duration_seconds"),
                        row.get("entered_event_id"), row.get("exited_event_id")))
                .collect(Collectors.toList());
    }

    private static Long secondsSinceStart(Object timestamp) {
        return timestamp == null ? null
                : Duration.between(START, ((java.sql.Timestamp) timestamp).toInstant()).getSeconds();
    }

    private static String row(String status, long entered, long exited, ObjectNode enteredBy, ObjectNode exitedBy) {
        return describe(status, entered, exited, exited - entered,
                enteredBy.get("eventId").asText(), exitedBy.get("eventId").asText());
    }

    private static String openRow(String status, long entered, ObjectNode enteredBy) {
        return describe(status, entered, null, null, enteredBy.get("eventId").asText(), null);
    }

    private static String describe(Object status, Object entered, Object exited, Object duration,
                                   Object enteredEventId, Object exitedEventId) {
        return String.format("%s from %s to %s, duration %s, events %s -> %s",
                status, entered, exited, duration, enteredEventId, exitedEventId);
    }
}
