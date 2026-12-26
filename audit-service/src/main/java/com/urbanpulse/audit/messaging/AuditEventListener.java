package com.urbanpulse.audit.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.audit.domain.AuditEventEnvelope;
import com.urbanpulse.audit.service.AuditEventIngestionService;
import com.urbanpulse.audit.service.IngestionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

// Consumes the audit subscriptions (ADR-35). With AUTO acknowledge mode the message is confirmed
// when this method returns, that is, after the ingestion transaction has been committed.
@Component
public class AuditEventListener {

    private static final Logger log = LoggerFactory.getLogger(AuditEventListener.class);

    private final ObjectMapper objectMapper;
    private final AuditEventIngestionService ingestionService;

    public AuditEventListener(ObjectMapper objectMapper, AuditEventIngestionService ingestionService) {
        this.objectMapper = objectMapper;
        this.ingestionService = ingestionService;
    }

    // Queue names come from the queue beans, built from AuditMessagingProperties. The raw body is
    // read here so the contract is only the JSON, not the publisher's content type or type headers.
    @RabbitListener(queues = {"#{@incidentEventsQueue.name}", "#{@userEventsQueue.name}"})
    public void onEvent(Message message) throws IOException {
        AuditEventEnvelope event = objectMapper.readValue(message.getBody(), AuditEventEnvelope.class);

        IngestionResult result = ingestionService.ingest(event);

        // Identifiers only: the payload never reaches the logs (ADR-21).
        log.info("Audit event {} [eventId={}, incidentId={}, correlationId={}]",
                result, event.getEventId(), event.getIncidentId(), event.getCorrelationId());
    }
}
