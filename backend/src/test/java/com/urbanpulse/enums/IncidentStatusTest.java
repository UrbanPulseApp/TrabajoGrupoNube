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
}
