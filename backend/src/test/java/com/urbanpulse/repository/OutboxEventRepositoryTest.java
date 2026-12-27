package com.urbanpulse.repository;

import com.urbanpulse.entity.OutboxEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Outbox table and its pending query (issue #115, ADR-35). The context only starts if Hibernate
 * validates the entity against the table created by Flyway. The test is not transactional because
 * the locks need real commits, so it empties the table of the isolated test schema.
 */
@SpringBootTest
@ActiveProfiles("test")
class OutboxEventRepositoryTest {

    // Well in the past, so that a clock difference between the JVM and PostgreSQL does not matter.
    private static final Instant BASE = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    @AfterEach
    void emptyOutbox() {
        jdbcTemplate.update("DELETE FROM urbanpulse_test.outbox_events");
    }

    @Test
    void shouldStoreTheEnvelopeAsJsonAndReadItBack() {
        OutboxEvent event = newEvent(BASE);
        event.setCreatedAt(null);
        event.setNextAttemptAt(null);
        UUID id = outboxEventRepository.save(event).getId();

        OutboxEvent stored = outboxEventRepository.findById(id).orElseThrow(AssertionError::new);

        assertThat(stored.getEventId()).isEqualTo(event.getEventId());
        assertThat(stored.getEventType()).isEqualTo("IncidentReported");
        assertThat(stored.getExchange()).isEqualTo("urbanpulse.incident-events");
        assertThat(stored.getRoutingKey()).isEqualTo("IncidentReported");
        assertThat(stored.getCreatedAt()).isNotNull();
        assertThat(stored.getNextAttemptAt()).isEqualTo(stored.getCreatedAt());
        assertThat(stored.getPublishedAt()).isNull();
        assertThat(stored.getAttempts()).isZero();
        assertThat(stored.getLastError()).isNull();
        // The operator only works if the column holds a JSON object, not a quoted string.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT payload ->> 'eventId' FROM outbox_events WHERE id = ?", String.class, id))
                .isEqualTo(event.getEventId().toString());
    }

    @Test
    void shouldReturnOnlyTheDueEventsFromOldestToNewest() {
        UUID third = save(newEvent(BASE.plusSeconds(3)));
        UUID first = save(newEvent(BASE.plusSeconds(1)));
        UUID second = save(newEvent(BASE.plusSeconds(2)));

        OutboxEvent published = newEvent(BASE);
        published.setPublishedAt(BASE.plusSeconds(5));
        save(published);

        OutboxEvent waitingForRetry = newEvent(BASE);
        waitingForRetry.setAttempts(1);
        waitingForRetry.setNextAttemptAt(Instant.now().plus(1, ChronoUnit.HOURS));
        save(waitingForRetry);

        assertThat(findPendingEventIds(10)).containsExactly(first, second, third);
        assertThat(findPendingEventIds(2)).containsExactly(first, second);
    }

    @Test
    void shouldSkipTheEventsLockedByAnotherInstance() throws Exception {
        UUID first = save(newEvent(BASE.plusSeconds(1)));
        UUID second = save(newEvent(BASE.plusSeconds(2)));
        ExecutorService otherInstance = Executors.newSingleThreadExecutor();
        try {
            new TransactionTemplate(transactionManager).execute(status -> {
                assertThat(eventIds(outboxEventRepository.findPendingForUpdate(1))).containsExactly(first);
                try {
                    assertThat(otherInstance.submit(() -> findPendingEventIds(10)).get(10, TimeUnit.SECONDS))
                            .containsExactly(second);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
                return null;
            });
        } finally {
            otherInstance.shutdownNow();
        }

        // Nothing was published, so both are available again once the locks are released.
        assertThat(findPendingEventIds(10)).containsExactly(first, second);
    }

    @Test
    void shouldRequireAnOpenTransactionToKeepTheLocks() {
        assertThatThrownBy(() -> outboxEventRepository.findPendingForUpdate(10))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void shouldRejectTheSameEventTwice() {
        OutboxEvent original = newEvent(BASE);
        save(original);
        OutboxEvent duplicate = newEvent(BASE);
        duplicate.setEventId(original.getEventId());

        assertThatThrownBy(() -> outboxEventRepository.save(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private UUID save(OutboxEvent event) {
        return outboxEventRepository.save(event).getEventId();
    }

    private List<UUID> findPendingEventIds(int batchSize) {
        return new TransactionTemplate(transactionManager)
                .execute(status -> eventIds(outboxEventRepository.findPendingForUpdate(batchSize)));
    }

    private static List<UUID> eventIds(List<OutboxEvent> events) {
        return events.stream().map(OutboxEvent::getEventId).collect(Collectors.toList());
    }

    private static OutboxEvent newEvent(Instant createdAt) {
        UUID eventId = UUID.randomUUID();
        OutboxEvent event = new OutboxEvent();
        event.setEventId(eventId);
        event.setEventType("IncidentReported");
        event.setExchange("urbanpulse.incident-events");
        event.setRoutingKey("IncidentReported");
        event.setPayload("{\"eventId\": \"" + eventId + "\", \"eventType\": \"IncidentReported\", "
                + "\"schemaVersion\": 1, \"payload\": {\"status\": \"REPORTED\"}}");
        event.setCreatedAt(createdAt);
        event.setNextAttemptAt(createdAt);
        return event;
    }
}
