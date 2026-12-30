package com.urbanpulse.audit.domain;

import java.util.Map;
import java.util.Set;

// Event types of the ADR-34 catalog known by this service, and the schema versions it accepts.
public final class AuditEventTypes {

    public static final String INCIDENT_REPORTED = "IncidentReported";
    public static final String INCIDENT_STATUS_CHANGED = "IncidentStatusChanged";
    public static final String USER_ACCOUNT_CREATED = "UserAccountCreated";

    // Versions are per event type. During a transition a type may accept several.
    private static final Map<String, Set<Integer>> SUPPORTED_VERSIONS = Map.of(
            INCIDENT_REPORTED, Set.of(1),
            INCIDENT_STATUS_CHANGED, Set.of(1),
            USER_ACCOUNT_CREATED, Set.of(1));

    // Future or reserved types (e.g. UserRoleChanged) are stored without a projection instead of
    // being sent to the dead letter queue.
    private static final Set<Integer> UNKNOWN_TYPE_VERSIONS = Set.of(1);

    private AuditEventTypes() {
    }

    // Returns true when an event with this type and version can be stored.
    public static boolean isSupported(String eventType, int schemaVersion) {
        if (eventType == null) {
            return false;
        }
        return SUPPORTED_VERSIONS.getOrDefault(eventType, UNKNOWN_TYPE_VERSIONS).contains(schemaVersion);
    }

    // Returns true for the types that move an incident to a new status.
    public static boolean isIncidentStatusEvent(String eventType) {
        return INCIDENT_REPORTED.equals(eventType) || INCIDENT_STATUS_CHANGED.equals(eventType);
    }
}
