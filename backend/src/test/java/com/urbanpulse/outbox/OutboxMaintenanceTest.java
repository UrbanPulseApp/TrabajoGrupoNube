package com.urbanpulse.outbox;

import com.urbanpulse.entity.OutboxEvent;
import com.urbanpulse.repository.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Purge and pending gauge of the outbox (issue #115, ADR-35), with the default retention of 7 days. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class OutboxMaintenanceTest {

    private static final Duration RETENTION = Duration.ofDays(7);

    @Autowired
    private OutboxPurgeJob purgeJob;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private MeterRegistry meterRegistry;

    @BeforeEach
    void emptyOutbox() {
        // Rolled back with the test.
        outboxEventRepository.deleteAllInBatch();
    }

    @Test
    void shouldDeleteOnlyTheEventsPublishedBeforeTheRetention() {
        Instant limit = Instant.now().minus(RETENTION);
        save(limit.minus(Duration.ofDays(30)), limit.minus(Duration.ofDays(30)));
        save(limit.minus(Duration.ofDays(30)), limit.minus(Duration.ofMinutes(5)));
        // Created long ago, but published within the retention.
        UUID recentlyPublished = save(limit.minus(Duration.ofDays(30)), limit.plus(Duration.ofMinutes(5)));
        UUID oldPending = save(limit.minus(Duration.ofDays(30)), null);
        UUID newPending = save(Instant.now(), null);

        purgeJob.purgePublished();

        assertThat(outboxEventRepository.findAll()).extracting(OutboxEvent::getEventId)
                .containsExactlyInAnyOrder(recentlyPublished, oldPending, newPending);
    }

    @Test
    void shouldReportTheNumberOfPendingEvents() {
        assertThat(pendingGauge()).isZero();

        save(Instant.now(), null);
        save(Instant.now(), null);
        save(Instant.now(), Instant.now());
        assertThat(pendingGauge()).isEqualTo(2);

        outboxEventRepository.findAll().forEach(event -> event.setPublishedAt(Instant.now()));
        assertThat(pendingGauge()).isZero();
    }

    private double pendingGauge() {
        return meterRegistry.get("outbox.events.pending").gauge().value();
    }

    private UUID save(Instant createdAt, Instant publishedAt) {
        OutboxEvent event = new OutboxEvent();
        event.setEventId(UUID.randomUUID());
        event.setEventType(AuditEventTypes.INCIDENT_REPORTED);
        event.setExchange(AuditEventTypes.INCIDENT_EVENTS_EXCHANGE);
        event.setRoutingKey(AuditEventTypes.INCIDENT_REPORTED_ROUTING_KEY);
        event.setPayload("{\"eventId\": \"" + event.getEventId() + "\"}");
        event.setCreatedAt(createdAt);
        event.setNextAttemptAt(createdAt);
        event.setPublishedAt(publishedAt);
        return outboxEventRepository.save(event).getEventId();
    }
}
