package com.urbanpulse.outbox;

import com.urbanpulse.repository.OutboxEventRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** Metrics of the outbox (ADR-35). */
@Component
public class OutboxMetrics {

    /**
     * Events not published yet. It stays close to zero while the broker works and grows while it is
     * down or has no queue for them. Counted on every read, so all the instances report the same value.
     */
    public static final String PENDING = "outbox.events.pending";

    public OutboxMetrics(MeterRegistry meterRegistry, OutboxEventRepository outboxEventRepository) {
        Gauge.builder(PENDING, outboxEventRepository, OutboxEventRepository::countByPublishedAtIsNull)
                .description("Outbox events not published to the broker yet")
                .register(meterRegistry);
    }
}
