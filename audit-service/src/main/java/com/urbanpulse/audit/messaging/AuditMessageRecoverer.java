package com.urbanpulse.audit.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.classify.Classifier;

import java.io.IOException;

// Decides what happens to a message once the retry policy gives up on it: transient failures go
// back to the queue, so no event is lost while the database is down, and the rest are rejected,
// so the broker moves them to the dead letter queue.
public class AuditMessageRecoverer implements MessageRecoverer {

    private final Classifier<Throwable, Boolean> transientFailures;
    private final ObjectMapper objectMapper;
    private final AuditEventMetrics metrics;

    public AuditMessageRecoverer(Classifier<Throwable, Boolean> transientFailures, ObjectMapper objectMapper,
                                 AuditEventMetrics metrics) {
        this.transientFailures = transientFailures;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
    }

    @Override
    public void recover(Message message, Throwable cause) {
        if (transientFailures.classify(cause)) {
            throw new ImmediateRequeueAmqpException("Transient failure, audit event requeued", cause);
        }
        metrics.deadLettered(readEventType(message));
        throw new AmqpRejectAndDontRequeueException("Audit event sent to the dead letter queue", cause);
    }

    // Best effort: the message may not even be JSON.
    private String readEventType(Message message) {
        try {
            return objectMapper.readTree(message.getBody()).path("eventType").asText(null);
        } catch (IOException ex) {
            return null;
        }
    }
}
