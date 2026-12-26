package com.urbanpulse.audit.messaging;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

// Metrics of the audit consumer (ADR-35). The counters always carry the eventType tag, because
// Prometheus requires the same tags on every series of a metric.
@Component
public class AuditEventMetrics {

    // Events processed successfully, duplicates included.
    public static final String CONSUMED = "audit.events.consumed";
    // Events discarded because they were already stored.
    public static final String DUPLICATES = "audit.events.duplicates";
    // Messages rejected without requeue, which the broker moves to the dead letter queue.
    public static final String DEAD_LETTERED = "audit.events.dead_lettered";

    // Seconds since the last event was stored, duplicates excluded. NaN until this process stores its
    // first event. It also grows when there is simply no activity, so on its own it is not a delay.
    public static final String LAST_RECEIVED_AGE = "audit.events.last_received_age_seconds";

    public static final String EVENT_TYPE_TAG = "eventType";
    public static final String UNKNOWN_EVENT_TYPE = "unknown";

    // Same maximum length as audit_events.event_type. Keeps garbage from invalid messages out of tags.
    private static final Pattern VALID_EVENT_TYPE = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");

    private final MeterRegistry meterRegistry;
    private final Clock clock;

    // Written by the consumer thread and read by the one that serves the metrics. Monotonic time, so
    // the age does not jump when the system clock is adjusted.
    private volatile Long lastStoredNanos;

    public AuditEventMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.clock = meterRegistry.config().clock();
        Gauge.builder(LAST_RECEIVED_AGE, this, AuditEventMetrics::lastReceivedAgeSeconds)
                .description("Seconds since the last audit event was stored")
                .register(meterRegistry);
    }

    public void stored() {
        lastStoredNanos = clock.monotonicTime();
    }

    public void consumed(String eventType) {
        increment(CONSUMED, eventType);
    }

    public void duplicate(String eventType) {
        increment(DUPLICATES, eventType);
    }

    public void deadLettered(String eventType) {
        increment(DEAD_LETTERED, eventType);
    }

    private double lastReceivedAgeSeconds() {
        Long storedAt = lastStoredNanos;
        if (storedAt == null) {
            return Double.NaN;
        }
        return (clock.monotonicTime() - storedAt) / (double) TimeUnit.SECONDS.toNanos(1);
    }

    private void increment(String name, String eventType) {
        boolean known = eventType != null && VALID_EVENT_TYPE.matcher(eventType).matches();
        meterRegistry.counter(name, EVENT_TYPE_TAG, known ? eventType : UNKNOWN_EVENT_TYPE).increment();
    }
}
