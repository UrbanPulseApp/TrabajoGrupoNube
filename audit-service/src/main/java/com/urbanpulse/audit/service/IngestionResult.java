package com.urbanpulse.audit.service;

// Outcome of ingesting an event that may be delivered more than once (ADR-35).
public enum IngestionResult {

    STORED,
    DUPLICATE
}
