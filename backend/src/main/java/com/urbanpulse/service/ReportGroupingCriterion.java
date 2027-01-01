package com.urbanpulse.service;

import com.urbanpulse.entity.Incident;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * When a report may describe the same problem as an existing incident (ADR-26): same category,
 * distance within a single configurable radius and incident still active. It only proposes
 * candidates: a person always confirms before anything is grouped.
 */
@Component
public class ReportGroupingCriterion {

    private final double radiusMeters;

    public ReportGroupingCriterion(
            @Value("${urbanpulse.reports.grouping-radius-meters:50}") double radiusMeters) {
        if (!(radiusMeters > 0)) {
            throw new IllegalArgumentException("REPORT_GROUPING_RADIUS_METERS must be greater than 0");
        }
        this.radiusMeters = radiusMeters;
    }

    public double getRadiusMeters() {
        return radiusMeters;
    }

    public boolean isCandidate(Incident incident, String category, double latitude, double longitude) {
        return incident.getStatus().isActive() && matches(incident, category, latitude, longitude);
    }

    /** Same category and close enough, whatever the status of the incident. */
    public boolean matches(Incident incident, String category, double latitude, double longitude) {
        return normalize(incident.getCategory()).equals(normalize(category))
                && IncidentService.calculateDistanceMeters(latitude, longitude,
                        incident.getLatitude(), incident.getLongitude()) <= radiusMeters;
    }

    // The category is optional: a missing one only matches another missing one.
    private String normalize(String category) {
        return StringUtils.hasText(category) ? category.trim().toLowerCase() : "";
    }
}
