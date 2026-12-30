package com.urbanpulse.outbox;

import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Confirmations, retries and backoff of the relay (ADR-35), without broker or database. */
class OutboxRelayTest {

    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");

    private OutboxEventRepository outboxEventRepository;
    private RabbitTemplate rabbitTemplate;
    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        outboxEventRepository = mock(OutboxEventRepository.class);
        rabbitTemplate = mock(RabbitTemplate.class);
        relay = new OutboxRelay(outboxEventRepository, rabbitTemplate,
                Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMillis(50));
    }

    @Test
    void shouldPublishAPersistentJsonMessageAndMarkTheEventWhenTheBrokerConfirms() {
        OutboxEvent event = pending(newEvent())[0];
        brokerAnswers(true, null);

        relay.publishPending();

        ArgumentCaptor<Message> message = ArgumentCaptor.forClass(Message.class);
        verify(rabbitTemplate).send(eq("urbanpulse.incident-events"), eq("incident.reported"), message.capture(),
                any(CorrelationData.class));
        assertThat(new String(message.getValue().getBody(), StandardCharsets.UTF_8)).isEqualTo(event.getPayload());
        assertThat(message.getValue().getMessageProperties().getContentType()).isEqualTo("application/json");
        assertThat(message.getValue().getMessageProperties().getDeliveryMode())
                .isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(message.getValue().getMessageProperties().getMessageId()).isEqualTo(event.getEventId().toString());
        assertThat(event.getPublishedAt()).isEqualTo(NOW);
        assertThat(event.getAttempts()).isZero();
    }

    @Test
    void shouldKeepTheEventPendingWhenTheBrokerIsDownAndPublishItWhenItComesBack() {
        OutboxEvent event = pending(newEvent())[0];
        brokerIsDown();

        relay.publishPending();

        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getNextAttemptAt()).isAfter(NOW);
        assertThat(event.getLastError()).contains("AmqpConnectException");

        brokerAnswers(true, null);
        relay.publishPending();

        assertThat(event.getPublishedAt()).isEqualTo(NOW);
    }

    @Test
    void shouldKeepTheEventPendingWhenTheBrokerRejectsIt() {
        OutboxEvent event = pending(newEvent())[0];
        brokerAnswers(false, "no exchange");

        relay.publishPending();

        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getLastError()).isEqualTo("Rejected by the broker: no exchange");
    }

    @Test
    void shouldKeepTheEventPendingWhenNoQueueReceivesIt() {
        OutboxEvent event = pending(newEvent())[0];
        // The broker returns the message and then confirms it.
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.setReturned(new ReturnedMessage(invocation.getArgument(2), 312, "NO_ROUTE",
                    invocation.getArgument(0), invocation.getArgument(1)));
            correlation.getFuture().set(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        relay.publishPending();

        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getNextAttemptAt()).isAfter(NOW);
        assertThat(event.getLastError()).isEqualTo("Returned by the broker: NO_ROUTE");
    }

    @Test
    void shouldKeepTheEventPendingWhenTheConfirmationDoesNotArrive() {
        OutboxEvent event = pending(newEvent())[0];

        // The mock sends the message, but nobody completes the confirmation.
        relay.publishPending();

        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getLastError()).isEqualTo("No broker confirmation after 50 ms");
    }

    @Test
    void shouldStopTheBatchAtTheFirstFailure() {
        OutboxEvent[] events = pending(newEvent(), newEvent(), newEvent());
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            boolean ack = correlation.getId().equals(events[0].getEventId().toString());
            correlation.getFuture().set(new CorrelationData.Confirm(ack, null));
            return null;
        }).when(rabbitTemplate).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        relay.publishPending();

        verify(rabbitTemplate, times(2))
                .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        assertThat(events[0].getPublishedAt()).isEqualTo(NOW);
        assertThat(events[1].getAttempts()).isEqualTo(1);
        assertThat(events[2].getAttempts()).isZero();
        assertThat(events[2].getPublishedAt()).isNull();
    }

    @Test
    void shouldNotPublishNewerEventsWhileAFailedOneWaitsForItsRetry() {
        pending(newEvent());
        when(outboxEventRepository.existsWaitingForRetry()).thenReturn(true);

        relay.publishPending();

        verify(rabbitTemplate, never())
                .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    // Limits of min(2^attempts seconds, 5 minutes) with a jitter of 25 %.
    @ParameterizedTest
    @CsvSource({"0, 1500, 2500", "1, 3000, 5000", "7, 192000, 320000", "8, 192000, 375000",
            "9, 225000, 375000", "5000, 225000, 375000"})
    void shouldBackOffExponentiallyUpToFiveMinutes(int previousAttempts, long minMillis, long maxMillis) {
        OutboxEvent event = pending(newEvent())[0];
        brokerIsDown();

        for (int repetition = 0; repetition < 100; repetition++) {
            event.setAttempts(previousAttempts);
            relay.publishPending();

            assertThat(event.getAttempts()).isEqualTo(previousAttempts + 1);
            assertThat(Duration.between(NOW, event.getNextAttemptAt()).toMillis()).isBetween(minMillis, maxMillis);
        }
    }

    @Test
    void shouldTrimALongErrorToTheColumnLength() {
        OutboxEvent event = pending(newEvent())[0];
        brokerAnswers(false, "x".repeat(2000));

        relay.publishPending();

        assertThat(event.getLastError()).hasSize(500);
    }

    @Test
    void shouldExistOnlyWhenItIsEnabled() {
        ApplicationContextRunner context = new ApplicationContextRunner()
                .withBean(OutboxEventRepository.class, () -> outboxEventRepository)
                .withBean(RabbitTemplate.class, () -> rabbitTemplate)
                .withUserConfiguration(OutboxRelay.class);

        context.withPropertyValues("urbanpulse.outbox.relay.enabled=true")
                .run(started -> assertThat(started).hasSingleBean(OutboxRelay.class));
        context.withPropertyValues("urbanpulse.outbox.relay.enabled=false")
                .run(started -> assertThat(started).doesNotHaveBean(OutboxRelay.class));
    }

    // ---------------------------------------------------------------- helpers

    private OutboxEvent[] pending(OutboxEvent... events) {
        when(outboxEventRepository.findPendingForUpdate(OutboxRelay.BATCH_SIZE)).thenReturn(Arrays.asList(events));
        return events;
    }

    private void brokerAnswers(boolean ack, String reason) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().set(new CorrelationData.Confirm(ack, reason));
            return null;
        }).when(rabbitTemplate).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    private void brokerIsDown() {
        doThrow(new AmqpConnectException(new ConnectException("Connection refused")))
                .when(rabbitTemplate).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    private static OutboxEvent newEvent() {
        OutboxEvent event = new OutboxEvent();
        event.setEventId(UUID.randomUUID());
        event.setEventType(AuditEventTypes.INCIDENT_REPORTED);
        event.setExchange(AuditEventTypes.INCIDENT_EVENTS_EXCHANGE);
        event.setRoutingKey(AuditEventTypes.INCIDENT_REPORTED_ROUTING_KEY);
        event.setPayload("{\"eventId\": \"" + event.getEventId() + "\", \"reason\": \"Farola caída\"}");
        event.setCreatedAt(NOW);
        event.setNextAttemptAt(NOW);
        return event;
    }
}
