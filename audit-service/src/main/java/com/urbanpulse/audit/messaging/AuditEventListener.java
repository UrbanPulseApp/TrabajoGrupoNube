package com.urbanpulse.audit.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.domain.AuditEventEnvelope;
import com.urbanpulse.audit.domain.AuditEventTypes;
import com.urbanpulse.audit.service.AuditEventIngestionService;
import com.urbanpulse.audit.service.IngestionResult;
import com.urbanpulse.audit.tracing.RequestId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

// Consumes the audit subscriptions (ADR-35). With AUTO acknowledge mode the message is confirmed
// when this method returns, that is, after the ingestion transaction has been committed.
// Invalid messages are rejected here; database failures are left to RabbitListenerConfiguration.
@Component
public class AuditEventListener {

    static final String EVENT_ID_MDC_KEY = "eventId";
    static final String INCIDENT_ID_MDC_KEY = "incidentId";

    private static final Logger log = LoggerFactory.getLogger(AuditEventListener.class);

    private final ObjectMapper objectMapper;
    private final AuditEventIngestionService ingestionService;
    private final AuditEventMetrics metrics;

    public AuditEventListener(ObjectMapper objectMapper, AuditEventIngestionService ingestionService,
                              AuditEventMetrics metrics) {
        this.objectMapper = objectMapper;
        this.ingestionService = ingestionService;
        this.metrics = metrics;
    }

    // Queue names come from the queue beans, built from AuditMessagingProperties. The raw body is
    // read here so the contract is only the JSON, not the publisher's content type or type headers.
    @RabbitListener(queues = {"#{@incidentEventsQueue.name}", "#{@userEventsQueue.name}"})
    public void onEvent(Message message) {
        AuditEventEnvelope event = parse(message);
        putMdc(event);
        try {
            rejectIfInvalid(event);

            IngestionResult result = ingestionService.ingest(event);

            // Recorded after the commit, so retried attempts are not counted.
            metrics.consumed(event.getEventType());
            if (result == IngestionResult.DUPLICATE) {
                metrics.duplicate(event.getEventType());
            } else {
                metrics.stored();
            }
            // Identifiers only: the payload never reaches the logs (ADR-21).
            log.info("Audit event {} [eventId={}, incidentId={}]",
                    result, event.getEventId(), event.getIncidentId());
        } finally {
            clearMdc();
        }
    }

    private AuditEventEnvelope parse(Message message) {
        AuditEventEnvelope event;
        try {
            event = objectMapper.readValue(message.getBody(), AuditEventEnvelope.class);
        } catch (JsonProcessingException ex) {
            // Jackson's message quotes the content, which must not be logged, so only the kind of
            // error is kept.
            throw new AmqpRejectAndDontRequeueException("Malformed audit event: " + ex.getClass().getSimpleName());
        } catch (IOException ex) {
            throw new AmqpRejectAndDontRequeueException("Unreadable audit event", ex);
        }
        if (event == null) {
            throw new AmqpRejectAndDontRequeueException("Empty audit event");
        }
        return event;
    }

    private void rejectIfInvalid(AuditEventEnvelope event) {
        String problem = findProblem(event);
        if (problem != null) {
            log.warn("Invalid audit event: {} [eventId={}, incidentId={}]",
                    problem, event.getEventId(), event.getIncidentId());
            throw new AmqpRejectAndDontRequeueException("Invalid audit event: " + problem);
        }
    }

    // incidentId, actor and correlationId are optional in the envelope (ADR-34).
    private String findProblem(AuditEventEnvelope event) {
        if (event.getEventId() == null) {
            return "eventId is missing";
        }
        if (event.getEventType() == null || event.getEventType().isBlank()) {
            return "eventType is missing";
        }
        if (!AuditEventTypes.isSupported(event.getEventType(), event.getSchemaVersion())) {
            return "unsupported schemaVersion " + event.getSchemaVersion();
        }
        if (event.getOccurredAt() == null) {
            return "occurredAt is missing";
        }
        if (event.getPayload() == null || !event.getPayload().isObject()) {
            return "payload is missing or is not an object";
        }
        return null;
    }

    // The correlationId is the X-Request-ID of the original request. Using the same MDC key as
    // RequestIdFilter lets the logs of the monolith and this service be joined by requestId.
    private void putMdc(AuditEventEnvelope event) {
        if (RequestId.isValid(event.getCorrelationId())) {
            MDC.put(RequestId.MDC_KEY, event.getCorrelationId());
        }
        if (event.getEventId() != null) {
            MDC.put(EVENT_ID_MDC_KEY, event.getEventId().toString());
        }
        if (event.getIncidentId() != null) {
            MDC.put(INCIDENT_ID_MDC_KEY, event.getIncidentId().toString());
        }
    }

    // Consumer threads are reused: without this the next message would log with stale ids.
    private void clearMdc() {
        MDC.remove(RequestId.MDC_KEY);
        MDC.remove(EVENT_ID_MDC_KEY);
        MDC.remove(INCIDENT_ID_MDC_KEY);
    }
}
