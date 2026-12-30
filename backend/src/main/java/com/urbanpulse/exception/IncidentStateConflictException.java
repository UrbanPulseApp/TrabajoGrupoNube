package com.urbanpulse.exception;

/**
 * The current state of an incident does not allow merging it, splitting it or adding files to it
 * (ADR-27), usually because it changed after the screen was loaded.
 */
public class IncidentStateConflictException extends RuntimeException {

    public IncidentStateConflictException(String message) {
        super(message);
    }
}
