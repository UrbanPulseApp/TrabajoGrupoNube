package com.urbanpulse.controller;

import com.urbanpulse.entity.Assignment;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.repository.AssignmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.StatusChangeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Keeps the incident status and its assignments consistent (RF11, RF12): an incident is ASSIGNED
 * only through a new assignment, and going back to VALIDATED cancels the active one.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "OPERATOR")
class IncidentAssignmentTransitionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private AssignmentRepository assignmentRepository;

    @Autowired
    private StatusChangeRepository statusChangeRepository;

    private Incident saveIncident(IncidentStatus status) {
        Incident incident = new Incident();
        incident.setTitle("Semáforo averiado");
        incident.setDescription("El semáforo permanece en rojo");
        incident.setCategory("TRAFFIC_LIGHT");
        incident.setLatitude(36.7213);
        incident.setLongitude(-4.4214);
        incident.setStatus(status);
        incident.setCreatedAt(LocalDateTime.now());
        return incidentRepository.save(incident);
    }

    private Assignment saveAssignment(UUID incidentId, AssignmentStatus status) {
        Assignment assignment = new Assignment();
        assignment.setIncidentId(incidentId);
        assignment.setDepartment("MOVILIDAD");
        assignment.setStatus(status);
        assignment.setAssignedAt(LocalDateTime.now());
        return assignmentRepository.save(assignment);
    }

    private ResultActions changeStatus(UUID incidentId, IncidentStatus target) throws Exception {
        return mockMvc.perform(patch("/api/incidents/" + incidentId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"" + target + "\"}"));
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class, names = {"VALIDATED", "REOPENED"})
    void shouldRejectAssignedWithoutAnAssignment(IncidentStatus current) throws Exception {
        Incident incident = saveIncident(current);

        changeStatus(incident.getId(), IncidentStatus.ASSIGNED)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_TRANSITION")))
                .andExpect(jsonPath("$.detail", containsString("asignación")));

        assertThat(incident.getStatus()).isEqualTo(current);
        assertThat(statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(incident.getId())).isEmpty();
    }

    @Test
    void shouldCancelTheActiveAssignmentWhenTheIncidentGoesBackToValidated() throws Exception {
        Incident incident = saveIncident(IncidentStatus.ASSIGNED);
        Assignment active = saveAssignment(incident.getId(), AssignmentStatus.ACTIVE);

        changeStatus(incident.getId(), IncidentStatus.VALIDATED)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("VALIDATED")));

        assertThat(active.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);
        assertThat(active.getCompletedAt()).isNotNull();
    }

    @Test
    void shouldAllowANewAssignmentAfterGoingBackToValidated() throws Exception {
        Incident incident = saveIncident(IncidentStatus.ASSIGNED);
        saveAssignment(incident.getId(), AssignmentStatus.ACTIVE);
        changeStatus(incident.getId(), IncidentStatus.VALIDATED).andExpect(status().isOk());

        mockMvc.perform(post("/api/incidents/" + incident.getId() + "/assignments")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"department\": \"ALUMBRADO\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("ACTIVE")));
    }

    @Test
    void shouldNotTouchClosedAssignmentsWhenTheIncidentGoesBackToValidated() throws Exception {
        Incident incident = saveIncident(IncidentStatus.ASSIGNED);
        Assignment completed = saveAssignment(incident.getId(), AssignmentStatus.COMPLETED);

        changeStatus(incident.getId(), IncidentStatus.VALIDATED).andExpect(status().isOk());

        assertThat(completed.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);
    }

    @Test
    void shouldKeepTheAssignmentActiveWhenWorkStarts() throws Exception {
        Incident incident = saveIncident(IncidentStatus.ASSIGNED);
        Assignment active = saveAssignment(incident.getId(), AssignmentStatus.ACTIVE);

        changeStatus(incident.getId(), IncidentStatus.IN_PROGRESS).andExpect(status().isOk());

        assertThat(active.getStatus()).isEqualTo(AssignmentStatus.ACTIVE);
    }
}
