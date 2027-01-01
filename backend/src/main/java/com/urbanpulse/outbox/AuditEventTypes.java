package com.urbanpulse.outbox;

import java.util.Map;

/**
 * Audit events published by the monolith (catalog of ADR-34) and where each one is sent: a topic
 * exchange of ADR-35 and its routing key.
 */
public final class AuditEventTypes {

    public static final String INCIDENT_REPORTED = "IncidentReported";
    public static final String INCIDENT_STATUS_CHANGED = "IncidentStatusChanged";

    public static final String INCIDENT_EVENTS_EXCHANGE = "urbanpulse.incident-events";
    /** For the account events of the catalog, which are not published yet. */
    public static final String USER_EVENTS_EXCHANGE = "urbanpulse.user-events";

    public static final String INCIDENT_REPORTED_ROUTING_KEY = "incident.reported";
    public static final String INCIDENT_STATUS_CHANGED_ROUTING_KEY = "incident.status-changed";

    private static final Map<String, String> EXCHANGES = Map.of(
            INCIDENT_REPORTED, INCIDENT_EVENTS_EXCHANGE,
            INCIDENT_STATUS_CHANGED, INCIDENT_EVENTS_EXCHANGE);

    private static final Map<String, String> ROUTING_KEYS = Map.of(
            INCIDENT_REPORTED, INCIDENT_REPORTED_ROUTING_KEY,
            INCIDENT_STATUS_CHANGED, INCIDENT_STATUS_CHANGED_ROUTING_KEY);

    private AuditEventTypes() {
    }

    static String exchangeOf(String eventType) {
        return find(EXCHANGES, eventType);
    }

    static String routingKeyOf(String eventType) {
        return find(ROUTING_KEYS, eventType);
    }

    private static String find(Map<String, String> values, String eventType) {
        String value = eventType == null ? null : values.get(eventType);
        if (value == null) {
            throw new IllegalArgumentException("Unknown audit event type: " + eventType);
        }
        return value;
    }
}
