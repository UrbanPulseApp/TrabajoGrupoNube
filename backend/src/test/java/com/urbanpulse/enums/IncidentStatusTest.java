package com.urbanpulse.enums;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class IncidentStatusTest {

    @Test
    void shouldConsiderActiveEveryStatusWithPendingWorkIncludingReopened() {
        assertThat(Arrays.stream(IncidentStatus.values()).filter(IncidentStatus::isActive))
                .containsExactlyInAnyOrder(IncidentStatus.REPORTED, IncidentStatus.VALIDATED,
                        IncidentStatus.ASSIGNED, IncidentStatus.IN_PROGRESS, IncidentStatus.REOPENED);
    }

    @Test
    void shouldOnlyReachMergedBeforeTheWorkStarts() {
        assertThat(Arrays.stream(IncidentStatus.values())
                .filter(status -> status.canTransitionTo(IncidentStatus.MERGED)))
                .containsExactlyInAnyOrder(IncidentStatus.REPORTED, IncidentStatus.VALIDATED);
    }

    @Test
    void shouldConsiderFinalTheStatusesWithoutAnyTransition() {
        assertThat(Arrays.stream(IncidentStatus.values()).filter(IncidentStatus::isFinal))
                .containsExactlyInAnyOrder(IncidentStatus.REJECTED, IncidentStatus.CLOSED, IncidentStatus.MERGED);
    }
}
