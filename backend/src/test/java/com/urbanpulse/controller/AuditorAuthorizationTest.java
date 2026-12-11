package com.urbanpulse.controller;

import com.urbanpulse.entity.Incident;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.repository.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies that the read-only AUDITOR role cannot perform any write operation
 * nor reach role-restricted endpoints, while it can still read public data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "AUDITOR")
class AuditorAuthorizationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IncidentRepository incidentRepository;

    private UUID createValidatedIncident() {
        Incident incident = new Incident();
        incident.setTitle("Semáforo averiado");
        incident.setDescription("El semáforo permanece en rojo");
        incident.setCategory("TRAFFIC_LIGHT");
        incident.setLatitude(36.7213);
        incident.setLongitude(-4.4214);
        incident.setStatus(IncidentStatus.VALIDATED);
        incident.setCreatedAt(LocalDateTime.now());
        return incidentRepository.save(incident).getId();
    }

    @Test
    void shouldReturnForbiddenWhenAuditorTransitionsIncident() throws Exception {
        UUID incidentId = createValidatedIncident();
        String json = "{\"status\": \"ASSIGNED\", \"reason\": \"Auditor should not change status\"}";

        mockMvc.perform(patch("/api/incidents/" + incidentId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")))
                .andExpect(jsonPath("$.status", is(403)))
                .andExpect(jsonPath("$.requestId").exists())
                .andExpect(header().exists("X-Request-ID"));
    }

    @Test
    void shouldReturnForbiddenWhenAuditorCreatesAssignment() throws Exception {
        UUID incidentId = createValidatedIncident();
        String json = "{\"department\": \"MOVILIDAD\", "
                + "\"teamId\": \"11111111-1111-1111-1111-111111111111\", "
                + "\"notes\": \"Revisar cruce peatonal\"}";

        mockMvc.perform(post("/api/incidents/" + incidentId + "/assignments")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldReturnForbiddenWhenAuditorCreatesIncident() throws Exception {
        String json = "{\"title\": \"Farola fundida\", "
                + "\"description\": \"La farola de la esquina no enciende\", "
                + "\"category\": \"LIGHTING\", "
                + "\"latitude\": 36.7213, \"longitude\": -4.4214}";

        mockMvc.perform(post("/api/incidents")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldReturnForbiddenWhenAuditorListsAssignments() throws Exception {
        UUID incidentId = createValidatedIncident();

        mockMvc.perform(get("/api/incidents/" + incidentId + "/assignments"))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldReturnForbiddenWhenAuditorReadsAnalyticsSummary() throws Exception {
        mockMvc.perform(get("/api/analytics/summary"))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldReturnForbiddenWhenAuditorCreatesManagedUser() throws Exception {
        String json = "{\"name\": \"Nuevo Auditor\", "
                + "\"email\": \"auditor.nuevo@urbanpulse.test\", "
                + "\"password\": \"SecurePassword123!\", "
                + "\"role\": \"AUDITOR\"}";

        mockMvc.perform(post("/api/admin/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldAllowAuditorToReadPublicIncident() throws Exception {
        UUID incidentId = createValidatedIncident();

        mockMvc.perform(get("/api/incidents/" + incidentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(incidentId.toString())));
    }

    @Test
    void shouldAllowAuditorToReadPublicStatusChanges() throws Exception {
        UUID incidentId = createValidatedIncident();

        mockMvc.perform(get("/api/incidents/" + incidentId + "/status-changes"))
                .andExpect(status().isOk());
    }
}
