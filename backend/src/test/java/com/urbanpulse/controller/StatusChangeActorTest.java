package com.urbanpulse.controller;

import com.jayway.jsonpath.JsonPath;
import com.urbanpulse.entity.Incident;
import com.urbanpulse.entity.StatusChange;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.IncidentStatus;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.IncidentRepository;
import com.urbanpulse.repository.StatusChangeRepository;
import com.urbanpulse.repository.UserRepository;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies that every status change stores the UUID of the authenticated actor
 * and that the public status-change history does not expose it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class StatusChangeActorTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private StatusChangeRepository statusChangeRepository;

    private User createOperator() {
        User operator = new User();
        operator.setName("Operadora de turno");
        operator.setEmail("operator." + UUID.randomUUID() + "@urbanpulse.test");
        operator.setRole(Role.OPERATOR);
        operator.setActive(true);
        return userRepository.save(operator);
    }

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

    private StatusChange findSingleChangeTo(UUID incidentId, IncidentStatus newStatus) {
        List<StatusChange> changes = statusChangeRepository.findByIncidentIdOrderByChangedAtAsc(incidentId);
        assertThat(changes).filteredOn(change -> change.getNewStatus() == newStatus).hasSize(1);
        return changes.stream()
                .filter(change -> change.getNewStatus() == newStatus)
                .findFirst()
                .orElseThrow(AssertionError::new);
    }

    private void transitionToRejected(UUID incidentId, User actor) throws Exception {
        mockMvc.perform(patch("/api/incidents/" + incidentId)
                        .with(user(actor.getEmail()).roles("OPERATOR"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REJECTED\", \"reason\": \"Fuera del ámbito municipal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("REJECTED")));
    }

    @Test
    void shouldStoreActorIdWhenIncidentIsCreated() throws Exception {
        User operator = createOperator();
        String json = "{\"title\": \"Farola fundida\", "
                + "\"description\": \"La farola de la esquina no enciende\", "
                + "\"category\": \"LIGHTING\", "
                + "\"latitude\": 36.7213, \"longitude\": -4.4214}";

        String body = mockMvc.perform(post("/api/incidents")
                        .with(user(operator.getEmail()).roles("OPERATOR"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID incidentId = UUID.fromString(JsonPath.read(body, "$.id"));

        StatusChange initialChange = findSingleChangeTo(incidentId, IncidentStatus.REPORTED);
        assertThat(initialChange.getPreviousStatus()).isNull();
        assertThat(initialChange.getActorId()).isEqualTo(operator.getId());
    }

    @Test
    void shouldStoreActorIdWhenIncidentIsTransitioned() throws Exception {
        User operator = createOperator();
        UUID incidentId = createValidatedIncident();

        transitionToRejected(incidentId, operator);

        StatusChange change = findSingleChangeTo(incidentId, IncidentStatus.REJECTED);
        assertThat(change.getPreviousStatus()).isEqualTo(IncidentStatus.VALIDATED);
        assertThat(change.getActorId()).isEqualTo(operator.getId());
    }

    @Test
    void shouldStoreActorIdWhenAssignmentIsCreated() throws Exception {
        User operator = createOperator();
        UUID incidentId = createValidatedIncident();
        String json = "{\"department\": \"MOVILIDAD\", "
                + "\"teamId\": \"11111111-1111-1111-1111-111111111111\", "
                + "\"notes\": \"Revisar cruce peatonal\"}";

        mockMvc.perform(post("/api/incidents/" + incidentId + "/assignments")
                        .with(user(operator.getEmail()).roles("OPERATOR"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated());

        StatusChange change = findSingleChangeTo(incidentId, IncidentStatus.ASSIGNED);
        assertThat(change.getPreviousStatus()).isEqualTo(IncidentStatus.VALIDATED);
        assertThat(change.getActorId()).isEqualTo(operator.getId());
    }

    @Test
    @WithMockUser(username = "ghost.operator@urbanpulse.test", roles = "OPERATOR")
    void shouldLeaveActorIdNullWhenAuthenticatedUserIsNotStored() throws Exception {
        UUID incidentId = createValidatedIncident();

        mockMvc.perform(patch("/api/incidents/" + incidentId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REJECTED\", \"reason\": \"Fuera del ámbito municipal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("REJECTED")));

        StatusChange change = findSingleChangeTo(incidentId, IncidentStatus.REJECTED);
        assertThat(change.getActorId()).isNull();
    }

    @Test
    void shouldNotExposeActorIdInPublicStatusChangeHistory() throws Exception {
        User operator = createOperator();
        UUID incidentId = createValidatedIncident();
        transitionToRejected(incidentId, operator);

        // The actor is stored, so its absence in the response is a deliberate omission.
        assertThat(findSingleChangeTo(incidentId, IncidentStatus.REJECTED).getActorId())
                .isEqualTo(operator.getId());

        mockMvc.perform(get("/api/incidents/" + incidentId + "/status-changes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].newStatus", is("REJECTED")))
                .andExpect(jsonPath("$[0].actorId").doesNotExist());
    }
}
