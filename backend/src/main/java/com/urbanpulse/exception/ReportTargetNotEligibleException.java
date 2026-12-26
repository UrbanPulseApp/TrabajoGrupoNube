package com.urbanpulse.exception;

/**
 * The incident that the citizen chose does not meet the grouping criterion (ADR-26), usually because
 * it changed after the form offered it.
 */
public class ReportTargetNotEligibleException extends RuntimeException {

    public ReportTargetNotEligibleException(String message) {
        super(message);
    }
}
