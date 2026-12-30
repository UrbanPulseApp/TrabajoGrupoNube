package com.urbanpulse.enums;

import java.util.Arrays;

public enum IncidentStatus {

    REPORTED,
    VALIDATED,
    REJECTED,
    ASSIGNED,
    IN_PROGRESS,
    RESOLVED,
    REOPENED,
    CLOSED,

    /** Absorbed by another incident, which keeps its reports (ADR-27). */
    MERGED;

    // Still being handled: other people can join it with their reports (ADR-26).
    public boolean isActive() {
        switch (this) {
            case REPORTED:
            case VALIDATED:
            case ASSIGNED:
            case IN_PROGRESS:
            case REOPENED:
                return true;
            default:
                return false;
        }
    }

    // Nothing else can happen to it.
    public boolean isFinal() {
        return Arrays.stream(values()).noneMatch(this::canTransitionTo);
    }

    // Transiciones permitidas del ciclo de vida (RF12).
    public boolean canTransitionTo(IncidentStatus target) {
        if (target == null || target == this) {
            return false;
        }
        switch (this) {
            case REPORTED:
                return target == VALIDATED || target == REJECTED || target == MERGED;
            case VALIDATED:
                return target == ASSIGNED || target == REJECTED || target == MERGED;
            case ASSIGNED:
                return target == IN_PROGRESS || target == VALIDATED;
            case IN_PROGRESS:
                return target == RESOLVED;
            case RESOLVED:
                return target == CLOSED || target == REOPENED;
            case REOPENED:
                return target == ASSIGNED || target == IN_PROGRESS;
            case REJECTED:
            case CLOSED:
            case MERGED:
            default:
                return false;
        }
    }
}