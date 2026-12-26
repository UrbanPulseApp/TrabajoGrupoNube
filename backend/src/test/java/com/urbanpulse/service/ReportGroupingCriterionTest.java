package com.urbanpulse.service;

import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.IncidentStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * When a report can join an existing incident (ADR-26): same category, within the radius and active.
 */
class ReportGroupingCriterionTest {

    private static final double LATITUDE = 36.7201;
    private static final double LONGITUDE = -4.4214;
    // One degree of latitude is about 111.2 km, so these offsets are about 44 m and 56 m.
    private static final double ABOUT_44_METERS = 0.0004;
    private static final double ABOUT_56_METERS = 0.0005;

    private final ReportGroupingCriterion criterion = new ReportGroupingCriterion(50);

    @Test
    void shouldAcceptAnActiveIncidentOfTheSameCategoryInsideTheRadius() {
        Incident incident = incident("STREET", IncidentStatus.VALIDATED);

        assertThat(criterion.isCandidate(incident, "STREET", LATITUDE + ABOUT_44_METERS, LONGITUDE)).isTrue();
    }

    @Test
    void shouldRejectAnIncidentOutsideTheRadius() {
        Incident incident = incident("STREET", IncidentStatus.VALIDATED);

        assertThat(criterion.isCandidate(incident, "STREET", LATITUDE + ABOUT_56_METERS, LONGITUDE)).isFalse();
    }

    @Test
    void shouldUseTheConfiguredRadius() {
        Incident incident = incident("STREET", IncidentStatus.VALIDATED);

        assertThat(new ReportGroupingCriterion(60)
                .isCandidate(incident, "STREET", LATITUDE + ABOUT_56_METERS, LONGITUDE)).isTrue();
    }

    @Test
    void shouldCompareCategoriesIgnoringCaseAndSurroundingSpaces() {
        Incident incident = incident("STREET", IncidentStatus.REPORTED);

        assertThat(criterion.isCandidate(incident, " street ", LATITUDE, LONGITUDE)).isTrue();
        assertThat(criterion.isCandidate(incident, "LIGHTING", LATITUDE, LONGITUDE)).isFalse();
    }

    @Test
    void shouldOnlyMatchAMissingCategoryWithAnotherMissingCategory() {
        assertThat(criterion.isCandidate(incident(null, IncidentStatus.REPORTED), "", LATITUDE, LONGITUDE)).isTrue();
        assertThat(criterion.isCandidate(incident("STREET", IncidentStatus.REPORTED), null, LATITUDE, LONGITUDE)).isFalse();
        assertThat(criterion.isCandidate(incident(null, IncidentStatus.REPORTED), "STREET", LATITUDE, LONGITUDE)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class, names = {"RESOLVED", "CLOSED", "REJECTED"})
    void shouldRejectAnIncidentThatIsNotActive(IncidentStatus status) {
        assertThat(criterion.isCandidate(incident("STREET", status), "STREET", LATITUDE, LONGITUDE)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -10, Double.NaN})
    void shouldRefuseToStartWithAnInvalidRadius(double radius) {
        assertThatThrownBy(() -> new ReportGroupingCriterion(radius))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("REPORT_GROUPING_RADIUS_METERS");
    }

    private Incident incident(String category, IncidentStatus status) {
        Incident incident = new Incident();
        incident.setCategory(category);
        incident.setStatus(status);
        incident.setLatitude(LATITUDE);
        incident.setLongitude(LONGITUDE);
        return incident;
    }
}
