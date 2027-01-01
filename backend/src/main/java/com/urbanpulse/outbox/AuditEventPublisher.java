package com.urbanpulse.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.repository.OutboxEventRepository;
import com.urbanpulse.service.CurrentUserProvider;
import com.urbanpulse.tracing.RequestId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Stores the audit events in the outbox (ADR-34, ADR-35). It never calls the broker: the relay
 * publishes the stored events later, so a broker failure cannot affect the incident flow.
 */
@Component
public class AuditEventPublisher {

    private static final int SCHEMA_VERSION = 1;

    private final OutboxEventRepository outboxEventRepository;
    private final CurrentUserProvider currentUserProvider;
    private final ObjectMapper objectMapper;

    public AuditEventPublisher(OutboxEventRepository outboxEventRepository, CurrentUserProvider currentUserProvider,
                               ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.currentUserProvider = currentUserProvider;
        this.objectMapper = objectMapper;
    }

    /**
     * Records an event in the transaction of the change it describes, so both are saved or neither
     * is. It fails if there is no transaction open.
     *
     * @param eventType one of {@link AuditEventTypes}
     * @param payload   data of that event type, such as {@link IncidentReportedPayload}. It must never
     *                  carry names, emails or passwords, so do not pass entities.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String eventType, UUID incidentId, Object payload) {
        Objects.requireNonNull(payload, "payload must not be null");
        AuditEventEnvelope envelope = new AuditEventEnvelope(
                UUID.randomUUID(),
                eventType,
                SCHEMA_VERSION,
                Instant.now(),
                incidentId,
                currentUserProvider.getCurrentActor().map(AuditEventEnvelope.Actor::from).orElse(null),
                RequestId.current().orElse(null),
                payload);

        OutboxEvent event = new OutboxEvent();
        event.setEventId(envelope.getEventId());
        event.setEventType(eventType);
        event.setExchange(AuditEventTypes.exchangeOf(eventType));
        event.setRoutingKey(AuditEventTypes.routingKeyOf(eventType));
        event.setPayload(serialize(envelope));
        outboxEventRepository.save(event);
    }

    private String serialize(AuditEventEnvelope envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException ex) {
            // Unchecked, so that the change is rolled back too instead of being left unaudited.
            throw new IllegalStateException("Could not serialize the audit event " + envelope.getEventType(), ex);
        }
    }
}
