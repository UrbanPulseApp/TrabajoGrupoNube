package com.urbanpulse.entity;

import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.ReportLinkType;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Incident is the root of the aggregate: reports are only created and counted through it (ADR-25).
 */
class IncidentReportsTest {

    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 23, 10, 0);

    @Test
    void shouldCopyTheIncidentDataIntoItsOriginalReport() {
        Incident incident = newIncident();
        UUID reporterId = UUID.randomUUID();

        Report report = incident.addOriginalReport(reporterId);

        assertThat(report.getIncident()).isSameAs(incident);
        assertThat(report.getReporterId()).isEqualTo(reporterId);
        assertThat(report.getDescription()).isEqualTo("Hay un bache en el carril bus");
        assertThat(report.getCategory()).isEqualTo("STREET");
        assertThat(report.getLatitude()).isEqualTo(36.7201);
        assertThat(report.getLongitude()).isEqualTo(-4.4214);
        assertThat(report.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(report.getLinkType()).isEqualTo(ReportLinkType.ORIGINAL);
    }

    @Test
    void shouldCountTheOriginalReport() {
        Incident incident = newIncident();

        incident.addOriginalReport(null);

        assertThat(incident.getReportCount()).isEqualTo(1);
        assertThat(incident.getLastReportedAt()).isEqualTo(CREATED_AT);
        assertThat(incident.getReports()).hasSize(1);
    }

    @Test
    void shouldKeepWhatTheCitizenReportedWhenTheIncidentIsCorrectedLater() {
        Incident incident = newIncident();
        Report report = incident.addOriginalReport(null);

        incident.setDescription("Bache validado por el operador");
        incident.setCategory("WATER");
        incident.setLatitude(36.0);
        incident.setLongitude(-4.0);

        assertThat(report.getDescription()).isEqualTo("Hay un bache en el carril bus");
        assertThat(report.getCategory()).isEqualTo("STREET");
        assertThat(report.getLatitude()).isEqualTo(36.7201);
        assertThat(report.getLongitude()).isEqualTo(-4.4214);
    }

    @Test
    void shouldRejectASecondOriginalReport() {
        Incident incident = newIncident();
        incident.addOriginalReport(null);

        assertThatThrownBy(() -> incident.addOriginalReport(UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(incident.getReportCount()).isEqualTo(1);
    }

    @Test
    void shouldNotAllowAddingReportsOutsideTheIncident() {
        Incident incident = newIncident();
        Report report = incident.addOriginalReport(null);

        assertThatThrownBy(() -> incident.getReports().add(report))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private Incident newIncident() {
        Incident incident = new Incident();
        incident.setTitle("Bache en la Alameda");
        incident.setDescription("Hay un bache en el carril bus");
        incident.setCategory("STREET");
        incident.setLatitude(36.7201);
        incident.setLongitude(-4.4214);
        incident.setStatus(IncidentStatus.REPORTED);
        incident.setCreatedAt(CREATED_AT);
        return incident;
    }
}
