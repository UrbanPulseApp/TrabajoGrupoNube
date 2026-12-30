package com.urbanpulse.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.OutboxEventRepository;
import com.urbanpulse.service.AuthenticatedActor;
import com.urbanpulse.service.CurrentUserProvider;
import com.urbanpulse.tracing.RequestId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Envelope built by the publisher (ADR-34), with the ObjectMapper configured by Spring Boot. */
@JsonTest
class AuditEventPublisherTest {

    private static final UUID INCIDENT_ID = UUID.randomUUID();
    private static final IncidentStatusChangedPayload PAYLOAD = new IncidentStatusChangedPayload(
            IncidentStatus.REPORTED, IncidentStatus.REJECTED, "Duplicated");

    @Autowired
    private ObjectMapper objectMapper;

    private OutboxEventRepository outboxEventRepository;
    private CurrentUserProvider currentUserProvider;
    private AuditEventPublisher publisher;

    @BeforeEach
    void setUp() {
        MDC.remove(RequestId.MDC_KEY);
        outboxEventRepository = mock(OutboxEventRepository.class);
        currentUserProvider = mock(CurrentUserProvider.class);
        when(currentUserProvider.getCurrentActor()).thenReturn(Optional.empty());
        publisher = new AuditEventPublisher(outboxEventRepository, currentUserProvider, objectMapper);
    }

    @AfterEach
    void tearDown() {
        MDC.remove(RequestId.MDC_KEY);
    }

    @Test
    void shouldBuildTheWholeEnvelope() throws Exception {
        UUID actorId = UUID.randomUUID();
        when(currentUserProvider.getCurrentActor())
                .thenReturn(Optional.of(new AuthenticatedActor(actorId, Role.OPERATOR)));
        MDC.put(RequestId.MDC_KEY, "request-42");
        Instant before = Instant.now();

        publisher.record(AuditEventTypes.INCIDENT_STATUS_CHANGED, INCIDENT_ID, PAYLOAD);

        OutboxEvent event = savedEvent();
        JsonNode envelope = objectMapper.readTree(event.getPayload());
        assertThat(envelope.get("eventId").asText()).isEqualTo(event.getEventId().toString());
        assertThat(envelope.get("eventType").asText()).isEqualTo("IncidentStatusChanged");
        assertThat(envelope.get("schemaVersion").isInt()).isTrue();
        assertThat(envelope.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(envelope.get("occurredAt").asText())
                .matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
        assertThat(Instant.parse(envelope.get("occurredAt").asText())).isBetween(before, Instant.now());
        assertThat(envelope.get("incidentId").asText()).isEqualTo(INCIDENT_ID.toString());
        assertThat(envelope.get("actor").get("actorId").asText()).isEqualTo(actorId.toString());
        assertThat(envelope.get("actor").get("role").asText()).isEqualTo("OPERATOR");
        assertThat(envelope.get("correlationId").asText()).isEqualTo("request-42");
        assertThat(envelope.get("payload").get("previousStatus").asText()).isEqualTo("REPORTED");
        assertThat(envelope.get("payload").get("newStatus").asText()).isEqualTo("REJECTED");
        assertThat(envelope.get("payload").get("reason").asText()).isEqualTo("Duplicated");
    }

    @Test
    void shouldLeaveTheActorNullWithoutAnAuthenticatedUser() throws Exception {
        publisher.record(AuditEventTypes.INCIDENT_STATUS_CHANGED, INCIDENT_ID, PAYLOAD);

        assertThat(savedEnvelope().get("actor").isNull()).isTrue();
    }

    @Test
    void shouldLeaveTheCorrelationIdNullOutsideARequest() throws Exception {
        publisher.record(AuditEventTypes.INCIDENT_STATUS_CHANGED, INCIDENT_ID, PAYLOAD);

        assertThat(savedEnvelope().get("correlationId").isNull()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "IncidentReported, urbanpulse.incident-events, incident.reported",
            "IncidentStatusChanged, urbanpulse.incident-events, incident.status-changed"})
    void shouldStoreTheExchangeAndRoutingKeyOfEachType(String eventType, String exchange, String routingKey) {
        publisher.record(eventType, INCIDENT_ID, PAYLOAD);

        OutboxEvent event = savedEvent();
        assertThat(event.getEventType()).isEqualTo(eventType);
        assertThat(event.getExchange()).isEqualTo(exchange);
        assertThat(event.getRoutingKey()).isEqualTo(routingKey);
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    void shouldRejectAnUnknownEventType() {
        assertThatThrownBy(() -> publisher.record("SomethingElse", INCIDENT_ID, PAYLOAD))
                .isInstanceOf(IllegalArgumentException.class);
        verify(outboxEventRepository, never()).save(any());
    }

    private JsonNode savedEnvelope() throws Exception {
        return objectMapper.readTree(savedEvent().getPayload());
    }

    private OutboxEvent savedEvent() {
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(captor.capture());
        return captor.getValue();
    }
}
