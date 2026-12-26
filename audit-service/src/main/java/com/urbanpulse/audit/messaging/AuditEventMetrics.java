package com.urbanpulse.audit.messaging;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

// Counters of the audit consumer (ADR-35). All of them always carry the eventType tag, because
// Prometheus requires the same tags on every series of a metric.
@Component
public class AuditEventMetrics {

    // Events processed successfully, duplicates included.
    public static final String CONSUMED = "audit.events.consumed";
    // Events discarded because they were already stored.
    public static final String DUPLICATES = "audit.events.duplicates";
    // Messages rejected without requeue, which the broker moves to the dead letter queue.
    public static final String DEAD_LETTERED = "audit.events.dead_lettered";

    public static final String EVENT_TYPE_TAG = "eventType";
    public static final String UNKNOWN_EVENT_TYPE = "unknown";

    // Same maximum length as audit_events.event_type. Keeps garbage from invalid messages out of tags.
    private static final Pattern VALID_EVENT_TYPE = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");

    private final MeterRegistry meterRegistry;

    public AuditEventMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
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

    private void increment(String name, String eventType) {
        boolean known = eventType != null && VALID_EVENT_TYPE.matcher(eventType).matches();
        meterRegistry.counter(name, EVENT_TYPE_TAG, known ? eventType : UNKNOWN_EVENT_TYPE).increment();
    }
}
