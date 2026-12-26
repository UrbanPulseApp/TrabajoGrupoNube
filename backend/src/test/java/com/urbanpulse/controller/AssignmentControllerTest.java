package com.urbanpulse.controller;

import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.AssignmentStatus;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.AssignmentRepository;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "OPERATOR")
class AssignmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private AssignmentRepository assignmentRepository;

    @Autowired
    private UserRepository userRepository;

    private UUID createIncident() {
        return createIncidentWithStatus(IncidentStatus.VALIDATED);
    }

    private UUID createIncidentWithStatus(IncidentStatus status) {
        Incident incident = new Incident();
        incident.setTitle("Semáforo averiado");
        incident.setDescription("El semáforo permanece en rojo");
        incident.setCategory("TRAFFIC_LIGHT");
        incident.setLatitude(36.7213);
        incident.setLongitude(-4.4214);
        incident.setStatus(status);
        incident.setCreatedAt(LocalDateTime.now());
        return incidentRepository.save(incident).getId();
    }

    private User saveUser(String name, Role role, boolean active) {
        User user = new User();
        user.setName(name);
        user.setEmail("assignments." + UUID.randomUUID() + "@urbanpulse.test");
        user.setRole(role);
        user.setActive(active);
        return userRepository.save(user);
    }

    private String assignmentJson(UUID technicianId) {
        return "{\"department\": \"MOVILIDAD\", \"technicianId\": \"" + technicianId + "\"}";
    }

    private void expectTechnicianRejected(UUID technicianId) throws Exception {
        UUID incidentId = createIncident();

        mockMvc.perform(post("/api/incidents/" + incidentId + "/assignments")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assignmentJson(technicianId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("BAD_REQUEST")))
                .andExpect(jsonPath("$.detail", containsString("técnico")));

        assertThat(assignmentRepository.existsByIncidentIdAndStatus(incidentId, AssignmentStatus.ACTIVE)).isFalse();
        assertThat(incidentRepository.findById(incidentId).orElseThrow(AssertionError::new).getStatus())
                .isEqualTo(IncidentStatus.VALIDATED);
    }

    @Test
    void shouldCreateAssignment() throws Exception {

        UUID incidentId = createIncident();

        //Nacho: saltos de línea escapados por compatibilidad con Java 11.
        String json = "{\n" +
                "    \"department\": \"MOVILIDAD\",\n" +
                "    \"teamId\": \"11111111-1111-1111-1111-111111111111\",\n" +
                "    \"notes\": \"Revisar cruce peatonal\"\n" +
                "}";

        mockMvc.perform(
                        post("/api/incidents/" + incidentId + "/assignments")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json)
                )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.incidentId", is(incidentId.toString())))
                .andExpect(jsonPath("$.department", is("MOVILIDAD")))
                .andExpect(jsonPath("$.teamId",
                        is("11111111-1111-1111-1111-111111111111")))
                .andExpect(jsonPath("$.status", is("ACTIVE")))
                .andExpect(jsonPath("$.notes", is("Revisar cruce peatonal")));
    }

    @Test
    void shouldReturnNotFoundWhenIncidentDoesNotExist() throws Exception {

        String json = "{\n" +
                "    \"department\": \"MOVILIDAD\"\n" +
                "}";

        mockMvc.perform(
                        post("/api/incidents/" + UUID.randomUUID() + "/assignments")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json)
                )
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")))
                .andExpect(jsonPath("$.requestId").exists());
    }

    @Test
    void shouldRejectAssignmentWhenIncidentNotValidated() throws Exception {

        // RF11/RF12: una incidencia REPORTED no puede asignarse directamente.
        UUID incidentId = createIncidentWithStatus(IncidentStatus.REPORTED);

        String json = "{\"department\": \"MOVILIDAD\"}";

        mockMvc.perform(
                post("/api/incidents/" + incidentId + "/assignments")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                                .content(json)
                )
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_TRANSITION")));
    }

    @Test
    void shouldRejectAssignmentWithoutDepartment() throws Exception {

        UUID incidentId = createIncident();

        mockMvc.perform(
                        post("/api/incidents/" + incidentId + "/assignments")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"notes\": \"sin departamento\"}")
                )
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.errors[0].field", is("department")));
}

    @Test
    void shouldListAssignmentsByIncident() throws Exception {

        UUID incidentId = createIncident();

        mockMvc.perform(
                post("/api/incidents/" + incidentId + "/assignments")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"department\": \"LIMPIEZA\"}")
        ).andExpect(status().isCreated());

        mockMvc.perform(get("/api/incidents/" + incidentId + "/assignments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].department", is("LIMPIEZA")));
    }

    // ---------------------------------------------------------------- technician (RF11)

    @Test
    void shouldAssignIncidentToAnActiveTechnician() throws Exception {
        UUID incidentId = createIncident();
        User technician = saveUser("Técnica Activa", Role.TECHNICIAN, true);

        mockMvc.perform(post("/api/incidents/" + incidentId + "/assignments")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assignmentJson(technician.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.technicianId", is(technician.getId().toString())))
                .andExpect(jsonPath("$.technicianName", is("Técnica Activa")));
    }

    @Test
    void shouldRejectUnknownTechnician() throws Exception {
        expectTechnicianRejected(UUID.randomUUID());
    }

    @Test
    void shouldRejectTechnicianIdOfAUserWithAnotherRole() throws Exception {
        expectTechnicianRejected(saveUser("Operador Activo", Role.OPERATOR, true).getId());
    }

    @Test
    void shouldRejectInactiveTechnician() throws Exception {
        expectTechnicianRejected(saveUser("Técnico Inactivo", Role.TECHNICIAN, false).getId());
    }

    @Test
    void shouldShowTheTechnicianNameInTheAssignmentListWithoutTheEmail() throws Exception {
        UUID incidentId = createIncident();
        User technician = saveUser("Técnica Activa", Role.TECHNICIAN, true);
        mockMvc.perform(post("/api/incidents/" + incidentId + "/assignments")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(assignmentJson(technician.getId()))).andExpect(status().isCreated());

        mockMvc.perform(get("/api/incidents/" + incidentId + "/assignments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].technicianName", is("Técnica Activa")))
                .andExpect(content().string(not(containsString(technician.getEmail()))));
    }

    @Test
    void shouldListAssignmentsWithoutTechnician() throws Exception {
        UUID incidentId = createIncident();
        mockMvc.perform(post("/api/incidents/" + incidentId + "/assignments")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"department\": \"LIMPIEZA\"}")).andExpect(status().isCreated());

        mockMvc.perform(get("/api/incidents/" + incidentId + "/assignments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].technicianId", is(nullValue())))
                .andExpect(jsonPath("$.content[0].technicianName", is(nullValue())));
    }

    // The public history must not reveal who does the work.
    @Test
    void shouldNotNameTheTechnicianInThePublicStatusHistory() throws Exception {
        UUID incidentId = createIncident();
        User technician = saveUser("Técnica Activa", Role.TECHNICIAN, true);
        mockMvc.perform(post("/api/incidents/" + incidentId + "/assignments")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(assignmentJson(technician.getId()))).andExpect(status().isCreated());

        mockMvc.perform(get("/api/incidents/" + incidentId + "/status-changes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reason", is("Asignada a MOVILIDAD")));
    }
}
