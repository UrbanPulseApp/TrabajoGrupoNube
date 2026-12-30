package com.urbanpulse.entity;

import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.ReportLinkType;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Collections;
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
    void shouldAddTheReportThatACitizenConfirmsAsTheSameProblem() {
        Incident incident = newIncident();
        incident.addOriginalReport(UUID.randomUUID());
        UUID neighbourId = UUID.randomUUID();
        LocalDateTime later = CREATED_AT.plusHours(3);

        Report report = incident.addConfirmedReport(neighbourId, "Sigue ahí y ya ha pinchado una moto",
                "STREET", 36.7202, -4.4215, later);

        assertThat(report.getLinkType()).isEqualTo(ReportLinkType.CITIZEN_CONFIRMED);
        assertThat(report.getReporterId()).isEqualTo(neighbourId);
        assertThat(report.getDescription()).isEqualTo("Sigue ahí y ya ha pinchado una moto");
        assertThat(report.getLatitude()).isEqualTo(36.7202);
        assertThat(report.getLongitude()).isEqualTo(-4.4215);
        assertThat(report.getCreatedAt()).isEqualTo(later);
        assertThat(incident.getReports()).hasSize(2);
        assertThat(incident.getReportCount()).isEqualTo(2);
        assertThat(incident.getLastReportedAt()).isEqualTo(later);
    }

    @Test
    void shouldNotMoveNorRewriteTheIncidentWhenAReportIsAdded() {
        Incident incident = newIncident();
        incident.addOriginalReport(null);

        incident.addConfirmedReport(UUID.randomUUID(), "Otro texto", "STREET", 36.7202, -4.4215,
                CREATED_AT.plusHours(3));

        assertThat(incident.getDescription()).isEqualTo("Hay un bache en el carril bus");
        assertThat(incident.getLatitude()).isEqualTo(36.7201);
        assertThat(incident.getLongitude()).isEqualTo(-4.4214);
        assertThat(incident.getCreatedAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void shouldCountDistinctPeopleInsteadOfReports() {
        Incident incident = newIncident();
        UUID reporterId = UUID.randomUUID();
        incident.addOriginalReport(reporterId);
        LocalDateTime later = CREATED_AT.plusDays(1);

        incident.addConfirmedReport(reporterId, "Vuelvo a avisar", "STREET", 36.7201, -4.4214, later);

        assertThat(incident.getReports()).hasSize(2);
        assertThat(incident.getReportCount()).isEqualTo(1);
        assertThat(incident.getLastReportedAt()).isEqualTo(later);
    }

    @Test
    void shouldCountEachReportWithoutAuthorAsADifferentPerson() {
        Incident incident = newIncident();
        incident.addOriginalReport(null);

        incident.addConfirmedReport(null, "Aviso sin autor", "STREET", 36.7201, -4.4214, CREATED_AT.plusDays(1));

        assertThat(incident.getReportCount()).isEqualTo(2);
    }

    @Test
    void shouldNotAllowAddingReportsOutsideTheIncident() {
        Incident incident = newIncident();
        Report report = incident.addOriginalReport(null);

        assertThatThrownBy(() -> incident.getReports().add(report))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // ---------------------------------------------------------------- merge and split (ADR-27)

    @Test
    void shouldTakeTheReportsOfTheAbsorbedIncident() {
        Incident principal = newIncident();
        principal.addOriginalReport(UUID.randomUUID());
        Incident duplicate = newIncident();
        LocalDateTime later = CREATED_AT.plusDays(2);
        Report first = duplicate.addOriginalReport(UUID.randomUUID());
        Report second = duplicate.addConfirmedReport(UUID.randomUUID(), "También lo veo", "STREET",
                36.7202, -4.4215, later);

        principal.absorb(duplicate);

        assertThat(principal.getReports()).hasSize(3).contains(first, second);
        assertThat(principal.getReportCount()).isEqualTo(3);
        assertThat(principal.getLastReportedAt()).isEqualTo(later);
        assertThat(first.getIncident()).isSameAs(principal);
        assertThat(first.getLinkType()).isEqualTo(ReportLinkType.MERGED);
        assertThat(second.getLinkType()).isEqualTo(ReportLinkType.MERGED);
        assertThat(duplicate.getReports()).isEmpty();
        assertThat(duplicate.getReportCount()).isZero();
    }

    @Test
    void shouldCountOnceThePersonWhoReportedBothMergedIncidents() {
        UUID reporterId = UUID.randomUUID();
        Incident principal = newIncident();
        principal.addOriginalReport(reporterId);
        Incident duplicate = newIncident();
        duplicate.addOriginalReport(reporterId);

        principal.absorb(duplicate);

        assertThat(principal.getReports()).hasSize(2);
        assertThat(principal.getReportCount()).isEqualTo(1);
    }

    @Test
    void shouldMoveOnlyTheChosenReportsToTheOtherIncident() {
        Incident source = newIncident();
        Report kept = source.addOriginalReport(UUID.randomUUID());
        Report moved = source.addConfirmedReport(UUID.randomUUID(), "Este es otro bache", "STREET",
                36.7203, -4.4216, CREATED_AT.plusDays(1));
        Incident other = newIncident();
        other.addOriginalReport(UUID.randomUUID());

        source.moveReportsTo(other, Collections.singletonList(moved));

        assertThat(source.getReports()).containsExactly(kept);
        assertThat(source.getReportCount()).isEqualTo(1);
        assertThat(source.getLastReportedAt()).isEqualTo(CREATED_AT);
        assertThat(other.getReports()).hasSize(2).contains(moved);
        assertThat(other.getReportCount()).isEqualTo(2);
        assertThat(moved.getIncident()).isSameAs(other);
        assertThat(moved.getLinkType()).isEqualTo(ReportLinkType.SPLIT);
        assertThat(moved.getDescription()).isEqualTo("Este es otro bache");
    }

    @Test
    void shouldNotLeaveAnIncidentWithoutReportsWhenSplitting() {
        Incident source = newIncident();
        Report only = source.addOriginalReport(null);

        assertThatThrownBy(() -> source.moveReportsTo(newIncident(), Collections.singletonList(only)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(source.getReports()).containsExactly(only);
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
