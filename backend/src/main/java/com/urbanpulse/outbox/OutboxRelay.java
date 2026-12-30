package com.urbanpulse.outbox;

import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Publishes the pending outbox events to the broker (polling publisher, ADR-35).
 *
 * <p>An event is marked as published only when the broker confirms it and at least one queue received
 * it: until a consumer creates its queue, the events wait in the outbox. If the confirmation is lost,
 * or the transaction cannot commit afterwards, the event is sent again: delivery is at least once and
 * the consumers discard duplicates by {@code eventId}.</p>
 */
@Component
@ConditionalOnProperty(name = "urbanpulse.outbox.relay.enabled", havingValue = "true")
public class OutboxRelay {

    static final int BATCH_SIZE = 50;
    static final Duration MAX_BACKOFF = Duration.ofMinutes(5);

    private static final Duration CONFIRM_TIMEOUT = Duration.ofSeconds(5);
    private static final double JITTER = 0.25;
    // Length of outbox_events.last_error.
    private static final int MAX_ERROR_LENGTH = 500;

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;
    private final Clock clock;
    private final Duration confirmTimeout;

    @Autowired
    public OutboxRelay(OutboxEventRepository outboxEventRepository, RabbitTemplate rabbitTemplate) {
        this(outboxEventRepository, rabbitTemplate, Clock.systemUTC(), CONFIRM_TIMEOUT);
    }

    OutboxRelay(OutboxEventRepository outboxEventRepository, RabbitTemplate rabbitTemplate, Clock clock,
                Duration confirmTimeout) {
        this.outboxEventRepository = outboxEventRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.clock = clock;
        this.confirmTimeout = confirmTimeout;
    }

    /**
     * Publishes one batch, oldest first. The events stay locked until the transaction ends, so another
     * instance skips them, and their changes are saved on commit because they are managed entities.
     */
    @Scheduled(fixedDelayString = "${urbanpulse.outbox.relay.delay-ms:1000}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> events = outboxEventRepository.findPendingForUpdate(BATCH_SIZE);
        // The query leaves out an event that is waiting for its retry. The newer ones have to wait for
        // it too, or they would overtake it.
        if (events.isEmpty() || outboxEventRepository.existsWaitingForRetry()) {
            return;
        }
        for (OutboxEvent event : events) {
            try {
                publish(event);
                event.setPublishedAt(clock.instant());
            } catch (PublishingFailedException ex) {
                scheduleRetry(event, ex.getMessage());
                return;
            }
        }
    }

    private void publish(OutboxEvent event) throws PublishingFailedException {
        CorrelationData correlation = new CorrelationData(event.getEventId().toString());
        try {
            rabbitTemplate.send(event.getExchange(), event.getRoutingKey(), toMessage(event), correlation);
            CorrelationData.Confirm confirm =
                    correlation.getFuture().get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!confirm.isAck()) {
                throw new PublishingFailedException("Rejected by the broker: " + confirm.getReason());
            }
            // A message without a queue is returned before its confirmation, which is positive anyway.
            if (correlation.getReturned() != null) {
                throw new PublishingFailedException("Returned by the broker: "
                        + correlation.getReturned().getReplyText());
            }
        } catch (TimeoutException ex) {
            throw new PublishingFailedException("No broker confirmation after " + confirmTimeout.toMillis() + " ms");
        } catch (InterruptedException ex) {
            // The application is stopping: the event is sent again after the restart.
            Thread.currentThread().interrupt();
            throw new PublishingFailedException("Interrupted while waiting for the broker confirmation");
        } catch (AmqpException | ExecutionException ex) {
            throw new PublishingFailedException(ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private Message toMessage(OutboxEvent event) {
        return MessageBuilder.withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(event.getEventId().toString())
                .build();
    }

    private void scheduleRetry(OutboxEvent event, String error) {
        int attempts = event.getAttempts() + 1;
        Instant nextAttemptAt = clock.instant().plus(backoff(attempts));
        event.setAttempts(attempts);
        event.setLastError(error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error);
        event.setNextAttemptAt(nextAttemptAt);
        // Identifiers only: the payload never reaches the logs (ADR-21).
        log.warn("Audit event not published; attempt {}, next one at {} [eventId={}]: {}",
                attempts, nextAttemptAt, event.getEventId(), event.getLastError());
    }

    /** min(2^attempts seconds, 5 minutes), plus or minus 25 % so that instances do not retry in step. */
    private static Duration backoff(int attempts) {
        double seconds = Math.min(Math.pow(2, attempts), MAX_BACKOFF.getSeconds());
        double factor = ThreadLocalRandom.current().nextDouble(1 - JITTER, 1 + JITTER);
        return Duration.ofMillis(Math.round(seconds * factor * 1000));
    }

    private static final class PublishingFailedException extends Exception {

        private PublishingFailedException(String message) {
            super(message);
        }
    }
}
