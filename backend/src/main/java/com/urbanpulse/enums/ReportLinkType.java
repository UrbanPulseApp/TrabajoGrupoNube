package com.urbanpulse.enums;

/**
 * How a citizen report got linked to its current incident (ADR-25).
 */
public enum ReportLinkType {

    /** The report that created the incident. */
    ORIGINAL,

    /** The citizen confirmed that the problem was already registered (ADR-26). */
    CITIZEN_CONFIRMED,

    /** Moved when its incident was merged into another one (ADR-27). */
    MERGED,

    /** Moved when an operator split its incident (ADR-27). */
    SPLIT
}
