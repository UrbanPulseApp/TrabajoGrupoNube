package com.urbanpulse.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.entity.StatusChange;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.OutboxEventRepository;
import com.urbanpulse.repository.StatusChangeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A broker outage neither blocks a status change nor loses its event (issue #115, ADR-35), with the
 * real relay and a real RabbitMQ.
 *
 * <p>It is not transactional, because the relay only sees committed events, so it deletes what it
 * creates. {@code @Testcontainers} goes first so that the context is closed before the container is
 * stopped, and {@code @DirtiesContext} stops the relay before it can publish the events of other
 * tests.</p>
 */
@Testcontainers
@SpringBootTest(properties = {
        "urbanpulse.outbox.relay.enabled=true",
        "urbanpulse.outbox.relay.delay-ms=200"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext
class OutboxBrokerOutageTest {

    private static final String QUEUE = "test.incident-events";
    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    @Container
    private static final RabbitMQContainer RABBIT =
            new RabbitMQContainer(DockerImageName.parse("rabbitmq:4-management"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private TopicExchange incidentEventsExchange;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private StatusChangeRepository statusChangeRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID incidentId;

    @DynamicPropertySource
    static void registerBrokerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }

    @BeforeEach
    void setUp() {
        emptyOutbox();
        incidentId = createReportedIncident();
        // Stands in for the queue of audit-service: without one, the broker returns the messages.
        Queue queue = new Queue(QUEUE);
        Binding everyIncidentEvent = BindingBuilder.bind(queue).to(incidentEventsExchange).with("#");
        amqpAdmin.declareQueue(queue);
        amqpAdmin.declareBinding(everyIncidentEvent);
    }

    @AfterEach
    void deleteCreatedData() {
        emptyOutbox();
        statusChangeRepository.deleteAll(statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(incidentId));
        incidentRepository.deleteById(incidentId);
    }

    @Test
    void shouldConfirmTheStatusChangeDuringAnOutageAndPublishItsEventWhenTheBrokerReturns() throws Exception {
        UUID eventId;

        pauseBroker();
        try {
            mockMvc.perform(patch("/api/incidents/" + incidentId)
                            .with(user("operator@urbanpulse.test").roles("OPERATOR"))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"VALIDATED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("VALIDATED"));

            assertThat(statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(incidentId))
                    .extracting(StatusChange::getNewStatus).containsExactly(IncidentStatus.VALIDATED);
            // A failed attempt proves that the event is pending because of the outage, and not just
            // because the relay has not run yet.
            await().atMost(TIMEOUT).untilAsserted(() ->
                    assertThat(singleOutboxEvent().getAttempts()).isPositive());
            OutboxEvent event = singleOutboxEvent();
            assertThat(event.getPublishedAt()).isNull();
            JsonNode envelope = objectMapper.readTree(event.getPayload());
            assertThat(envelope.get("eventType").asText()).isEqualTo("IncidentStatusChanged");
            assertThat(envelope.get("incidentId").asText()).isEqualTo(incidentId.toString());
            eventId = event.getEventId();
        } finally {
            unpauseBroker();
        }

        await().atMost(TIMEOUT).untilAsserted(() ->
                assertThat(outboxEventRepository.countByPublishedAtIsNull()).isZero());
        // The message may be in the queue twice, because delivery is at least once: reading one is enough.
        Message message = await().atMost(TIMEOUT).until(() -> rabbitTemplate.receive(QUEUE), received -> received != null);
        assertThat(message.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());
        JsonNode published = objectMapper.readTree(message.getBody());
        assertThat(published.get("eventId").asText()).isEqualTo(eventId.toString());
        assertThat(published.get("incidentId").asText()).isEqualTo(incidentId.toString());
        assertThat(published.get("payload").get("newStatus").asText()).isEqualTo("VALIDATED");
    }

    // ---------------------------------------------------------------- helpers

    // Pausing keeps the mapped port, which would change if the container were restarted.
    private void pauseBroker() {
        DockerClientFactory.instance().client().pauseContainerCmd(RABBIT.getContainerId()).exec();
    }

    private void unpauseBroker() {
        DockerClientFactory.instance().client().unpauseContainerCmd(RABBIT.getContainerId()).exec();
    }

    private OutboxEvent singleOutboxEvent() {
        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(1);
        return events.get(0);
    }

    private UUID createReportedIncident() {
        Incident incident = new Incident();
        incident.setTitle("Semáforo averiado");
        incident.setDescription("El semáforo permanece en rojo");
        incident.setCategory("TRAFFIC_LIGHT");
        incident.setLatitude(36.7213);
        incident.setLongitude(-4.4214);
        incident.setStatus(IncidentStatus.REPORTED);
        incident.setCreatedAt(LocalDateTime.now());
        return incidentRepository.save(incident).getId();
    }

    private void emptyOutbox() {
        jdbcTemplate.update("DELETE FROM urbanpulse_test.outbox_events");
    }
}
