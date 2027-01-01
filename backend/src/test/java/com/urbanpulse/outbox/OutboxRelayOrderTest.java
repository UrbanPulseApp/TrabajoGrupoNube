package com.urbanpulse.outbox;

import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.repository.OutboxEventRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.ConnectException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * The relay with the real outbox table and a simulated broker (ADR-35): publishing order and what is
 * stored after each run. It is not transactional because every run has its own transaction, so it
 * empties the outbox of the test schema.
 */
@SpringBootTest
@ActiveProfiles("test")
class OutboxRelayOrderTest {

    private static final Instant BASE = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> published = new ArrayList<>();
    private boolean brokerDown;
    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        emptyOutbox();
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            if (brokerDown) {
                throw new AmqpConnectException(new ConnectException("Connection refused"));
            }
            CorrelationData correlation = invocation.getArgument(3);
            published.add(UUID.fromString(correlation.getId()));
            correlation.getFuture().set(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        relay = new OutboxRelay(outboxEventRepository, rabbitTemplate);
    }

    @AfterEach
    void emptyOutbox() {
        jdbcTemplate.update("DELETE FROM urbanpulse_test.outbox_events");
    }

    @Test
    void shouldPublishInCreationOrder() {
        UUID third = save(3);
        UUID first = save(1);
        UUID second = save(2);

        runRelay();

        assertThat(published).containsExactly(first, second, third);
        assertThat(pendingCount()).isZero();
    }

    @Test
    void shouldKeepTheOrderWhenTheBrokerFailsAndComesBack() {
        UUID first = save(1);
        UUID second = save(2);
        brokerDown = true;

        runRelay();

        OutboxEvent failed = find(first);
        assertThat(failed.getPublishedAt()).isNull();
        assertThat(failed.getAttempts()).isEqualTo(1);
        assertThat(failed.getNextAttemptAt()).isAfter(Instant.now());
        assertThat(failed.getLastError()).contains("Connection refused");
        assertThat(find(second).getAttempts()).isZero();

        // The broker is back, but the first event still waits: the second one must not overtake it.
        brokerDown = false;
        runRelay();
        assertThat(published).isEmpty();

        jdbcTemplate.update("UPDATE outbox_events SET next_attempt_at = now() - interval '1 second' "
                + "WHERE event_id = ?", first);
        runRelay();

        assertThat(published).containsExactly(first, second);
        assertThat(find(first).getPublishedAt()).isNotNull();
        assertThat(pendingCount()).isZero();

        // Nothing is sent twice.
        runRelay();
        assertThat(published).hasSize(2);
    }

    // The relay built here is not a Spring proxy, so the test opens the transaction of each run.
    private void runRelay() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> relay.publishPending());
    }

    private int pendingCount() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE published_at IS NULL", Integer.class);
    }

    private OutboxEvent find(UUID eventId) {
        return outboxEventRepository.findAll().stream()
                .filter(event -> event.getEventId().equals(eventId))
                .findFirst()
                .orElseThrow(AssertionError::new);
    }

    private UUID save(int secondsAfterBase) {
        OutboxEvent event = new OutboxEvent();
        event.setEventId(UUID.randomUUID());
        event.setEventType(AuditEventTypes.INCIDENT_REPORTED);
        event.setExchange(AuditEventTypes.INCIDENT_EVENTS_EXCHANGE);
        event.setRoutingKey(AuditEventTypes.INCIDENT_REPORTED_ROUTING_KEY);
        event.setPayload("{\"eventId\": \"" + event.getEventId() + "\"}");
        event.setCreatedAt(BASE.plusSeconds(secondsAfterBase));
        event.setNextAttemptAt(BASE.plusSeconds(secondsAfterBase));
        return outboxEventRepository.save(event).getEventId();
    }
}
